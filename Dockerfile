# ---- Stage 1: Build ----
FROM eclipse-temurin:17-jdk AS build
WORKDIR /workspace

# Install Maven directly (more reliable than wrapper in Docker)
ARG MAVEN_VERSION=3.9.6
RUN apt-get update && apt-get install -y curl unzip && \
    curl -fsSL https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/${MAVEN_VERSION}/apache-maven-${MAVEN_VERSION}-bin.tar.gz \
    | tar -xz -C /opt && \
    ln -s /opt/apache-maven-${MAVEN_VERSION}/bin/mvn /usr/local/bin/mvn

# Copy pom first for dependency layer caching
COPY pom.xml .
RUN mvn dependency:go-offline -B

# Copy sources and build
COPY src src
RUN mvn package -DskipTests -B

# ---- Stage 2: Runtime ----
FROM eclipse-temurin:17-jre
WORKDIR /app

# Create logs directory
RUN mkdir -p /app/logs

# Copy the built jar
COPY --from=build /workspace/target/*.jar app.jar

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "app.jar"]
