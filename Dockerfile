# Imagem do Execution Service. Java 21 no build e no runtime, igual ao CI.
FROM eclipse-temurin:21-jdk AS build
WORKDIR /app
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw -B -q dependency:go-offline
COPY src/ src/
RUN ./mvnw -B -q -DskipTests package

FROM eclipse-temurin:21-jre
# Usuário sem privilégios (o Deployment também exige runAsNonRoot).
RUN groupadd --system --gid 10001 app && useradd --system --uid 10001 --gid app --no-create-home app
WORKDIR /app
COPY --from=build /app/target/oficina-fase4-execution-service-1.0.0.jar app.jar
USER 10001:10001
EXPOSE 3000
# Heap proporcional ao limite de memória do container; encerra em OutOfMemory para o Kubernetes recriar o pod.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
ENTRYPOINT ["java", "-jar", "app.jar"]
