package br.com.oficina.executionservice.bdd;

import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

/** DynamoDB Local único para a suíte BDD (o Cucumber não usa a extensão JUnit do Testcontainers). */
final class BddDynamoDb {
    private static final boolean AVAILABLE = DockerClientFactory.instance().isDockerAvailable();
    private static final GenericContainer<?> CONTAINER = AVAILABLE ? start() : null;

    private BddDynamoDb() {
    }

    @SuppressWarnings("resource") // vive até o fim da JVM; o Ryuk do Testcontainers remove o container
    private static GenericContainer<?> start() {
        var container = new GenericContainer<>(DockerImageName.parse("amazon/dynamodb-local:2.5.4"))
                .withCommand("-jar", "DynamoDBLocal.jar", "-inMemory", "-sharedDb")
                .withExposedPorts(8000);
        container.start();
        return container;
    }

    static boolean available() {
        return AVAILABLE;
    }

    static String endpoint() {
        return AVAILABLE ? "http://" + CONTAINER.getHost() + ":" + CONTAINER.getMappedPort(8000) : "http://127.0.0.1:1";
    }
}
