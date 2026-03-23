plugins {
    `java-library`
}

val jjwtVersion: String = project.property("jjwtVersion") as String

dependencies {
    api("io.jsonwebtoken:jjwt-api:$jjwtVersion")
    runtimeOnly("io.jsonwebtoken:jjwt-impl:$jjwtVersion")
    runtimeOnly("io.jsonwebtoken:jjwt-jackson:$jjwtVersion")

    // Jackson for DTO serialization (no Spring dependency)
    implementation("com.fasterxml.jackson.core:jackson-databind:2.18.3")

    // Spring Web annotations only (compileOnly -- no Spring Boot starter)
    compileOnly("org.springframework:spring-web:6.2.5")
    compileOnly("jakarta.validation:jakarta.validation-api:3.1.1")

    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testImplementation("org.mockito:mockito-core:5.14.2")
    // spring-webmvc: GlobalExceptionHandler 직접 호출 테스트를 위한 ResponseEntity 등 사용
    testImplementation("org.springframework:spring-webmvc:6.2.5")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.11.4")
}
