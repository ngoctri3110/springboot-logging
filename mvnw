#!/bin/sh
# Maven Wrapper bootstrap script
# Downloads Maven if not present, then runs it
set -e

MAVEN_WRAPPER_JAR=".mvn/wrapper/maven-wrapper.jar"
MAVEN_WRAPPER_PROPERTIES=".mvn/wrapper/maven-wrapper.properties"

# Determine Maven home
if [ -z "$MAVEN_HOME" ]; then
    MAVEN_HOME="$HOME/.m2/wrapper/dists"
fi

# Read distribution URL
distributionUrl=$(grep -oP 'distributionUrl=\K.*' "$MAVEN_WRAPPER_PROPERTIES" 2>/dev/null || echo "")

if [ -z "$distributionUrl" ]; then
    echo "Error: Could not read distributionUrl from $MAVEN_WRAPPER_PROPERTIES"
    exit 1
fi

# If mvn is available on PATH, use it directly
if command -v mvn > /dev/null 2>&1; then
    exec mvn "$@"
fi

# Download and extract Maven
MAVEN_VERSION=$(echo "$distributionUrl" | grep -oP 'apache-maven-\K[0-9.]+')
MAVEN_DIR="$MAVEN_HOME/apache-maven-$MAVEN_VERSION"

if [ ! -d "$MAVEN_DIR" ]; then
    echo "Downloading Maven $MAVEN_VERSION..."
    mkdir -p "$MAVEN_HOME"
    TMP_FILE=$(mktemp /tmp/maven-XXXXXX.zip)
    curl -fsSL "$distributionUrl" -o "$TMP_FILE"
    unzip -qo "$TMP_FILE" -d "$MAVEN_HOME"
    rm -f "$TMP_FILE"
fi

exec "$MAVEN_DIR/bin/mvn" "$@"
