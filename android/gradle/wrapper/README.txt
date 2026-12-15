The standard gradle-wrapper.jar binary is not checked into this repo.
Instead, ../gradlew is a small POSIX shell launcher that guarantees the
pinned Gradle version (8.14.9, matching gradle-wrapper.properties): it
uses a matching system Gradle if one is on PATH, otherwise downloads the
pinned distribution from services.gradle.org into GRADLE_USER_HOME and
reuses it. It also installs the Android SDK platform 36 via sdkmanager
when ANDROID_HOME is set but the platform is missing (bare CI runners).

This keeps local and CI builds on exactly the same Gradle version
without depending on workflow-level provisioning. If you prefer the
standard wrapper, run `gradle wrapper --gradle-version 8.14.9` once and
commit the generated gradle-wrapper.jar + gradlew.bat; nothing else in
the build depends on the shell launcher.
