import com.vanniktech.maven.publish.JavadocJar
import com.vanniktech.maven.publish.KotlinJvm
import com.vanniktech.maven.publish.SonatypeHost

plugins {
    `java-library`
    alias(libs.plugins.mavenPublish)
}

dependencies {
    // Version, NamespacedKey, ByteMessage (protocol data types)
    api(libs.mycelium)
    // Component, Audience, BossBar, Title — roots use the standard Adventure API
    api(libs.adventure.api)
}

mavenPublishing {
    publishToMavenCentral(SonatypeHost.CENTRAL_PORTAL, automaticRelease = false)
    signAllPublications()
    coordinates("lol.simeon", "husk-api", version.toString())
    // Empty javadoc jar: Dokka's pipeline does not yet run on the JDK 25 toolchain.
    configure(KotlinJvm(javadocJar = JavadocJar.Empty(), sourcesJar = true))

    pom {
        name.set("Husk API")
        description.set("API for writing roots against Husk, a lightweight multi-version Minecraft server.")
        url.set("https://github.com/DerSimeon/Husk")
        licenses {
            license {
                name.set("MIT License")
                url.set("https://opensource.org/licenses/MIT")
            }
        }
        developers {
            developer {
                id.set("DerSimeon")
                name.set("Simeon L")
            }
        }
        scm {
            url.set("https://github.com/DerSimeon/Husk")
            connection.set("scm:git:https://github.com/DerSimeon/Husk.git")
            developerConnection.set("scm:git:ssh://git@github.com/DerSimeon/Husk.git")
        }
    }
}
