plugins {
    `java-test-fixtures`
}

dependencies {
    api("com.fasterxml.jackson.core:jackson-annotations:2.18.3")

    implementation("com.github.f4b6a3:uuid-creator:6.1.0")
    implementation("com.google.zxing:core:3.5.3")
    implementation("com.google.zxing:javase:3.5.3")

    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testImplementation("com.fasterxml.jackson.core:jackson-databind:2.18.3")
    testImplementation("com.fasterxml.jackson.datatype:jackson-datatype-jsr310:2.18.3")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
