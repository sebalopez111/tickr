.PHONY: debug test deploy

GRADLEW := ./gradlew
ADB ?= adb
PACKAGE := com.tickr.watch
DEBUG_APK := app/build/outputs/apk/debug/app-debug.apk

JAVA_HOME ?= $(shell \
	if [ -x /opt/homebrew/opt/openjdk@17/bin/java ]; then \
		printf '%s' /opt/homebrew/opt/openjdk@17; \
	elif [ -x /usr/local/opt/openjdk@17/bin/java ]; then \
		printf '%s' /usr/local/opt/openjdk@17; \
	elif [ -x /opt/homebrew/opt/openjdk@21/bin/java ]; then \
		printf '%s' /opt/homebrew/opt/openjdk@21; \
	elif [ -x /usr/local/opt/openjdk@21/bin/java ]; then \
		printf '%s' /usr/local/opt/openjdk@21; \
	elif command -v /usr/libexec/java_home >/dev/null 2>&1; then \
		/usr/libexec/java_home -v 17 2>/dev/null || /usr/libexec/java_home -v 21 2>/dev/null; \
	fi)

export JAVA_HOME
export PATH := $(JAVA_HOME)/bin:$(PATH)

debug:
	$(GRADLEW) assembleDebug

test:
	$(GRADLEW) testDebugUnitTest

deploy: debug
	$(ADB) install -r $(DEBUG_APK)
	$(ADB) shell am start -n $(PACKAGE)/.MainActivity
