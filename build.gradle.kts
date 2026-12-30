plugins {
    id("com.gtnewhorizons.gtnhconvention")
}

// Working copy is not a git clone, so git-based versioning is disabled (see gradle.properties).
extra["modVersion"] = "0.1.120"

apply(from = "gradle/embedded-blades.gradle")

tasks.withType<JavaCompile>().configureEach {
    options.annotationProcessorPath = configurations.annotationProcessor.get()
}
