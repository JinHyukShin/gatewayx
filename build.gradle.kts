plugins {
    java
    id("org.springframework.boot") version "${property("springBootVersion")}" apply false
    id("io.spring.dependency-management") version "${property("springDependencyManagementVersion")}" apply false
}

val javaVersion: String by project
val springBootVersion: String by project
val springCloudVersion: String by project
val jjwtVersion: String by project

allprojects {
    group = "${property("group")}"
    version = "${property("version")}"

    repositories {
        mavenCentral()
    }
}

subprojects {
    apply(plugin = "java")

    java {
        toolchain {
            languageVersion.set(JavaLanguageVersion.of(javaVersion))
        }
    }

    tasks.withType<JavaCompile> {
        options.encoding = "UTF-8"
    }

    tasks.withType<Test> {
        useJUnitPlatform()
    }
}
