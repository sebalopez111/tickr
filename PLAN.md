# Tickr — Plan de implementación

App Wear OS para Galaxy Watch Ultra 2 que muestra datos financieros en formato de tarjetas (LTRP + lista de instrumentos), sin backend propio: la configuración vive en el reloj y los precios se consultan a la API pública de Yahoo Finance.

---

## 1. Decisiones confirmadas

| Tema | Decisión |
|---|---|
| Plataforma | Wear OS (One UI Watch) + Kotlin + **Jetpack Compose for Wear OS** |
| Conexión | Vía teléfono o standalone (WiFi/LTE) — el stack de red de Android lo resuelve solo |
| Persistencia | **Todo en el reloj** (DataStore), sin app de teléfono complementaria |
| UI principal | Lista compacta: **tarjeta LTRP fija arriba** + tarjetas de stocks con scroll |
| Interacción stocks | Solo lista compacta (sin pantalla de detalle) |
| Gráfico intradía | Serie de puntos cada **15 min** del día de trading (`range=1d&interval=15m`) |
| Mercados | Solo EE.UU. (formato estándar: `AAPL`, `MELI`, `SPY`…) |
| Refresh | Al abrir + manual (pull/rotary) + timer automático mientras la app está visible |
| Idioma / moneda | UI en inglés, montos en USD |
| Entorno | Emulador de Wear OS primero, luego reloj físico |

---

## 2. Fórmula LTRP (especificación exacta)

Por cada **año de asignación** `Y` se cargan dos valores en la config:
- `A_Y` = monto total otorgado en ese año (USD)
- `P_Y` = precio de MELI al momento del otorgamiento (USD)

```
acciones_Y        = 0.5 × A_Y / P_Y            # 50% convertido en acciones al otorgar
cuotas_devengadas = clamp(año_actual − Y, 0, 6) # empieza a pagar en Y+1, una por año

valor_cuota(i, avg60) = 0.65 × [ 0.5 × (A_Y / 6)          # 50% a valor nominal
                               + (acciones_Y / 6) × avg60 ] # 50% ajustado a MELI

Acumulado (hoy) = Σ_Y  Σ_{i=1..cuotas_devengadas(Y)}  valor_cuota(i, avg60)
```

Donde **`avg60`** = promedio de los **últimos 60 cierres diarios** de MELI (solo días de trading).

Notas:
- El **×0.65 (impuestos)** se aplica al resultado de cada cuota (a ambas mitades).
- Solo se acumulan las **cuotas ya devengadas** hasta la fecha; las futuras no entran en el total.
- Supuestos a validar en la primera corrida: el valor nominal de la mitad nominal es 1:1 en USD, y una cuota devenga el 1 de enero del año siguiente al otorgamiento.

### Gráfico de la tarjeta LTRP
Eje X = últimos 60 cierres de MELI · Eje Y = **acumulado recalculado** con el `avg60` corrido hasta ese cierre. Es decir, para cada cierre `c_t` se computa `avg60_t = media(c_{t−59..t})` y se evalúa la fórmula de acumulado con ese valor → se ve la evolución del valor del bono.
Para poder calcular `avg60` en el primer punto de la ventana se pide histórico de **~6 meses** (`range=6mo&interval=1d`).

---

## 3. Arquitectura

Módulo único `:app`, organizado por capas:

```
app/src/main/java/com/tickr/
├── data/
│   ├── remote/        YahooFinanceService (Retrofit + kotlinx.serialization), DTOs
│   ├── local/         DataStore (config JSON + caché de quotes)
│   └── repo/          QuotesRepository, ConfigRepository, LtrpRepository
├── domain/
│   ├── model/         Stock, Quote, IntradayPoint, LtrpGrant, LtrpSnapshot
│   └── ltrp/          LtrpCalculator (Kotlin puro, sin Android → unit tests)
└── ui/
    ├── theme/         Material 3 Wear theme (AMOLED black, gain/loss colors)
    ├── components/    StockCard, LtrpCard, SparklineChart, LtrpChart, StaleBadge
    └── screens/       HomeScreen, SettingsScreen, StockEditScreen, LtrpEditScreen
```

**Stack**: Kotlin, Compose for Wear OS (`androidx.wear.compose.material3`), Horologist (scrolling rotary, pull-to-refresh, loading), Retrofit + OkHttp + kotlinx.serialization, DataStore Preferences (JSON serializado), Navigation Compose para Wear.

**Min SDK 30 / Target SDK latest** (Galaxy Watch Ultra 2 = Wear OS 6).

---

## 4. Integración con Yahoo Finance (sin backend)

Endpoints públicos (`query1/query2.finance.yahoo.com`):

| Uso | Request |
|---|---|
| Tarjeta de stock (precio, prev. close, serie intradía) | `v8/finance/chart/{SYM}?range=1d&interval=15m` → `meta.regularMarketPrice`, `meta.chartPreviousClose` + `indicators.quote[0]` |
| MELI: avg60 + gráfico LTRP | `v8/finance/chart/MELI?range=6mo&interval=1d` → cierres diarios |

- El `v8/finance/chart` **no requiere crumb/cookie** (a diferencia de `v7/finance/quote`), por eso es el endpoint base.
- Request en paralelo por símbolo (máx. ~8 stocks: fan-out con `coroutineScope` + semáforo), timeout 8 s, 1 reintento con backoff.
- **Nombre del instrumento**: se carga manualmente al agregar el símbolo (campo `displayName` en la config). Es robusto y no depende de endpoints de Yahoo que sí requieren crumb.
- Contingencia: si Yahoo empieza a exigir `crumb`, se agrega flujo cookie + `/v1/test/getcrumb` detrás de un interceptor (ya contemplado en el diseño del client).
- User-Agent de navegador en las requests para reducir bloqueos.

**Política de datos**: al abrir → fetch; pull/rotary-refresh → fetch; timer de 5 min mientras `HomeScreen` está en foreground (coroutine ligada al lifecycle, se cancela en `onStop`). Si falla la red, se muestra la **caché local con badge "as of HH:MM"** en vez de error.

---

## 5. Pantallas y UI (consistente con Galaxy Watch UI)

### 5.1 Home
- `ScalingLazyColumn` con **rotary/bezel scrolling** (Horologist).
- **Tarjeta LTRP fija arriba** (sticky header): valor acumulado neto (grande), `avg60` actual, sparkline de los últimos 60 cierres.
- **Tarjetas de stock** debajo, cada una:
  - Ticker + nombre corto del instrumento
  - Precio (grande, monoespaciado)
  - `%` y diferencia absoluta vs cierre anterior, en verde/rojo con `▲/▼`
  - Sparkline intradía del día con fill degradado
- Indicador de refresh (circular progress) y badge de datos stale.
- Pull-to-refresh con gesto de arrastre + botón de refresh.
- Estados: skeleton loading (fade-in de tarjetas), error con retry, empty state ("Add symbols in settings").

### 5.2 Settings (gear desde Home)
- **Symbols**: lista con agregar (ticker + nombre), borrar (swipe/long-press), reordenar.
- **LTRP**: lista de asignaciones por año — agregar/editar/borrar año con `A_Y` y `P_Y`; además mostrar el total cargado y las cuotas devengadas por año.
- Inputs numéricos con teclado numérico Wear + steppers para no teclear de más en pantalla chica.

### 5.3 Estética
- Fondo AMOLED negro, cards con esquinas redondeadas tipo "pill", tipografía del sistema (respeta `fontScale`), tamaños táctiles ≥48 dp.
- Verde/rojo para ganancia/pérdida; sparklines con stroke sutil + gradiente.
- Animaciones mínimas: fade-in de tarjetas, transiciones de pantalla con `fadeIn`/`scaleIn` propios de Wear.

---

## 6. Persistencia (DataStore)

Claves JSON serializadas con kotlinx.serialization:
- `stocks.json` → `[{symbol, displayName, sortOrder}]`
- `ltrp.json` → `[{year, amount, grantPrice}]`
- `quotes_cache.json` → último payload + `fetchedAt` (para mostrar datos al abrir sin red)

---

## 7. Testing

- **Unit tests del `LtrpCalculator`**: fórmula exacta (incluye ×0.65, corte de cuotas devengadas, promedio de 60), casos borde (año futuro, 0 cuotas, 6 cuotas, P_Y = 0).
- Tests del parseo de respuestas Yahoo con fixtures JSON.
- Fake de `QuotesRepository` para UI states (loading/error/stale).
- Pruebas manuales en emulador Wear OS (round 450×450) y luego en el Ultra 2.

---

## 8. Fases de implementación

1. **Setup**: proyecto Android/Wear OS en Android Studio, emulador, tema Wear M3, navegación, Horologist. ✅ pantalla vacía navegando.
2. **Data layer**: client de Yahoo (chart endpoint), modelos, `QuotesRepository` con caché + tests de parseo. ✅
3. **Config local**: `ConfigRepository` (stocks + LTRP) sobre DataStore + tests. ✅
4. **Home con stocks**: tarjetas, sparkline intradía, refresh (open/manual/timer), estados loading/error/stale. ✅
5. **LTRP**: `LtrpCalculator` + unit tests, tarjeta LTRP con acumulado + gráfico de 60 cierres. ✅
6. **Settings**: CRUD de símbolos y de asignaciones LTRP.
7. **Pulido**: empty states, a11y (títulos de contenido), batería (cancelar timers en background), icono/launcher, versión para el reloj físico.

---

## 9. Riesgos y mitigaciones

| Riesgo | Mitigación |
|---|---|
| Yahoo es una API no oficial: puede pedir crumb o rate-limit | Endpoint `v8/chart` sin crumb, backoff, interceptor con cookie+crumb preparado, caché local siempre utilizable |
| Mercados cerrados / pre-market sin serie intradía | Usar `chartPreviousClose` como referencia y mostrar badge "market closed" |
| Pantalla chica = datos densos | Priorizar precio y %; sparkline como apoyo, sin ejes ni leyendas |
| Batería con refresh automático | Timer solo en foreground, 5 min, requests agrupadas en paralelo |
| Config y caché de quotes comparten un DataStore: cada escritura de caché re-emite `config.instruments` | El refresh solo se dispara ante un cambio real de la watchlist (`list != instruments`), más dedupe de la corrida en vuelo; cubierto por test de regresión |
| Supuestos de la fórmula LTRP (fecha de devengo, nominal 1:1) | Aislados en `LtrpCalculator` con constants configurables para ajustar fácil |
