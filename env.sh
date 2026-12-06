# source me: toolchain in user space (2026-12-06)
export JAVA_HOME="$HOME/.local/opt/jdk-21.0.13.1+2"
export ANDROID_HOME="$HOME/Android/Sdk"
export PATH="$JAVA_HOME/bin:$HOME/.local/opt/gradle-9.7.1/bin:$ANDROID_HOME/platform-tools:$PATH"
export GRADLE_OPTS="-Xmx1536m"
export ORG_GRADLE_PROJECT_org_gradle_jvmargs="-Xmx1536m"
