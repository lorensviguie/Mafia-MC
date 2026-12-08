plugins {
    java
}

group = "fr.lorens"
version = "0.1.0"

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://maven.maxhenkel.de/repository/public")
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:1.21.4-R0.1-SNAPSHOT")
    compileOnly("de.maxhenkel.voicechat:voicechat-api:2.5.0")
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(21))
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(21)
}

tasks.processResources {
    filteringCharset = "UTF-8"
    filesMatching("plugin.yml") {
        expand("version" to project.version)
    }
}

// Noms de Mojang à l'exécution (surbrillance des vivants, hud/GhostVision).
tasks.jar {
    manifest {
        attributes("paperweight-mappings-namespace" to "mojang")
    }
}

// Le resource pack (src/main/pack) est zippé et rangé dans le jar sous le nom mafia-pack.zip.
val resourcePackZip by tasks.registering(Zip::class) {
    from("src/main/pack")
    archiveFileName.set("mafia-pack.zip")
    destinationDirectory.set(layout.buildDirectory.dir("generated/pack"))
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

tasks.processResources {
    from(resourcePackZip)
}
