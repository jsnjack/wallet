BINARY  := wallet
VERSION := 0.0.0
MONOVA  := $(shell which monova 2> /dev/null)
APK     := app/build/outputs/apk/debug/app-debug.apk
RELEASE_APK := app/build/outputs/apk/release/app-release-unsigned.apk
# The personal app key: the debug keystore that local builds and every
# published build are signed with (AGENTS.md, "Signing").
KEYSTORE ?= $(HOME)/.android/debug.keystore
# SHA-256 of the app key's certificate. Every machine that releases needs the
# keystore holding it: an APK signed with another key cannot update the
# installed app ("App not installed"), so release-apk refuses it.
APP_CERT_SHA256 := 53d59cccec238bea3efb034a95734a69134d15b220330c2bab7ebedbb6613ebf

version:
ifdef MONOVA
override VERSION = $(shell monova 2> /dev/null || echo 0.0.0)
else
	$(info "Install monova with: grm install jsnjack/monova")
endif

# Any Java 17 or newer runtime starts ./gradlew. Gradle runs the build on
# JDK 25 (gradle/gradle-daemon-jvm.properties), downloading it into
# ~/.gradle/jdks/ when no JDK 25 is installed.
GRADLE = set -e; \
	if [ -z "$$JAVA_HOME" ] && ! command -v java >/dev/null 2>&1; then \
	  echo "Install a Java runtime to start Gradle with: sudo dnf install java-25-openjdk-headless"; exit 1; \
	fi; \
	SDK=$${ANDROID_HOME:-$$(sed -n 's/^sdk.dir=//p' local.properties 2>/dev/null)}; \
	if [ ! -d "$$SDK/platforms/android-37.0" ] || [ ! -d "$$SDK/build-tools/37.0.0" ]; then \
	  echo "==> need the Android SDK with platform 37.0 and build tools 37.0.0 (see README.md)"; exit 1; \
	fi; \
	./gradlew --quiet -PappVersion=$(VERSION)

test:
	$(GRADLE) :app:testDebugUnitTest

lint:
	$(GRADLE) :app:lintDebug

# Debug-signed for now: personal sideload, and the debug signature lets each
# build update the installed app in place.
build: version
	$(GRADLE) :app:assembleDebug
	@mkdir -p bin
	cp $(APK) bin/$(BINARY).apk

# Every agent session loads AGENTS.md whole, and Codex reads only its first
# 32 KiB: keep it under the limit (AGENTS.universal.md, "AGENTS.md size").
AGENTS_MAX_BYTES ?= 30000
agents-size:
	@size=$$(wc -c < AGENTS.md); \
	if [ "$$size" -gt $(AGENTS_MAX_BYTES) ]; then \
	  echo "AGENTS.md is $$size bytes, over the $(AGENTS_MAX_BYTES)-byte limit: move detail to docs/ (AGENTS.universal.md, \"AGENTS.md size\")"; \
	  exit 1; \
	fi

# Kotlin has no formatter or vet step here yet: build compiles with warnings
# shown, and Android lint covers the static checks.
check: build test lint agents-size
	@echo "==> make check: all green"

# Writes the Gradle lockfiles again after a dependency or toolchain change.
# The dependency report covers configurations no build step resolves, and
# the build steps of check and release-apk cover the ones only a task
# resolves, such as androidApis (AGENTS.android.md, "Project and toolchain").
# The release build runs on its own, as in make release: in one run with
# lint, lint failed reading release sources that the build was rewriting.
lock:
	rm -f settings-gradle.lockfile buildscript-gradle.lockfile app/gradle.lockfile
	$(GRADLE) --write-locks :app:dependencies :app:assembleDebug :app:testDebugUnitTest :app:lintDebug >/dev/null
	$(GRADLE) --write-locks :app:assembleRelease >/dev/null

install: build
	adb install -r bin/$(BINARY).apk

# Counts, HTTP statuses and errors only; card names and numbers are never logged.
logs:
	adb logcat -s Wallet

# Refresh the bundled airport table (IATA code → city) from OurAirports.
airports:
	./scripts/airports.sh app/src/main/assets/airports.tsv

# --fail keeps an HTTP error page from replacing a convention file.
STANDARDS_URL := https://raw.githubusercontent.com/jsnjack/standards/master
STANDARDS     := AGENTS.universal.md AGENTS.android.md
standards:
	@for f in $(STANDARDS); do \
	  curl -fsSL "$(STANDARDS_URL)/$$f" -o "$$f.tmp" && mv "$$f.tmp" "$$f" || { rm -f "$$f.tmp"; exit 1; }; \
	done

release-preflight:
	@test -z "$$(git status --porcelain)" || { echo "Commit your changes and push master before make release."; exit 1; }
	@test "$$(git rev-parse HEAD)" = "$$(git ls-remote origin refs/heads/master | cut -f1)" || { echo "Push this commit to origin/master before make release."; exit 1; }

# The APK for the GitHub release: minified and not debuggable, and signed
# with the personal key so it installs over the published app. The debug APK
# from `make build` stays local: installed over the real app it would let adb
# read the card database.
release-apk: version
	$(GRADLE) :app:assembleRelease
	@mkdir -p bin/release
	set -e; \
	SIGNER=$${ANDROID_HOME:-$$(sed -n 's/^sdk.dir=//p' local.properties 2>/dev/null)}/build-tools/37.0.0/apksigner; \
	"$$SIGNER" sign --ks $(KEYSTORE) --ks-pass pass:android --ks-key-alias androiddebugkey \
	  --out bin/release/$(BINARY).apk $(RELEASE_APK); \
	"$$SIGNER" verify bin/release/$(BINARY).apk; \
	CERT=$$("$$SIGNER" verify --print-certs bin/release/$(BINARY).apk 2>/dev/null | sed -n 's/.*certificate SHA-256 digest: //p' | head -1); \
	if [ "$$CERT" != "$(APP_CERT_SHA256)" ]; then \
	  rm -f bin/release/$(BINARY).apk bin/release/$(BINARY).apk.idsig; \
	  echo "$(KEYSTORE) signs with certificate $$CERT, not the app key $(APP_CERT_SHA256)."; \
	  echo "Copy the keystore holding the app key from the machine that signed earlier releases to $(KEYSTORE)."; \
	  exit 1; \
	fi

release: release-preflight check release-apk
	grm release jsnjack/$(BINARY) -f bin/release/$(BINARY).apk -t "v`monova`"
	$(MAKE) publish-apk

# The install page https://jsnjack.github.io/android-apps/ offers every app's
# latest APK from the "apps" release of jsnjack/android-apps.
INSTALL_PAGE := jsnjack/android-apps

# publish-apk puts the signed release APK on the install page, replacing the
# previous one, labelled with the version the page shows. make release runs
# it last; run it again to retry.
publish-apk: release-preflight release-apk
	@command -v gh >/dev/null 2>&1 || { echo "Install GitHub CLI with: sudo dnf install gh"; exit 1; }
	@gh auth status --hostname github.com >/dev/null
	gh release upload apps "bin/release/$(BINARY).apk#$$(monova)" --clobber --repo $(INSTALL_PAGE)
	@echo "==> on the install page: https://jsnjack.github.io/android-apps/"

clean:
	rm -rf app/build build bin/

.PHONY: lock version test lint build agents-size check install logs airports standards release-preflight release-apk release publish-apk clean
