import com.varabyte.kobweb.gradle.application.util.configAsKobwebApplication
import kotlinx.html.link
import kotlinx.html.meta
import kotlinx.html.script
import kotlinx.html.unsafe

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kobweb.application)
    alias(libs.plugins.kotlinx.serialization)
    jacoco
}

group = "ar.com.martinrevert.web"
version = "1.0-SNAPSHOT"

kobweb {
    app {
        index {
            description.set("Martin Revert — Ingeniero de Software en Argentina. Desarrollo Android, Kotlin Multiplatform, Java, Spring Boot, GraalVM y arquitectura de productos digitales.")
            head.add {
                meta(name = "author", content = "Martin Revert")
                meta(name = "robots", content = "index, follow, max-image-preview:large, max-snippet:-1, max-video-preview:-1")
                meta(name = "theme-color", content = "#07090F")
                link(rel = "canonical", href = "https://martinrevert.com.ar/")

                // Open Graph
                meta { attributes["property"] = "og:type"; content = "website" }
                meta { attributes["property"] = "og:url"; content = "https://martinrevert.com.ar/" }
                meta { attributes["property"] = "og:title"; content = "Martin Revert — Software Engineer & Product Builder" }
                meta { attributes["property"] = "og:description"; content = "Passionate about building things. Technic, yes, but with product vision ALWAYS. Portfolio, CV interactivo y Blog técnico." }
                meta { attributes["property"] = "og:locale"; content = "es_AR" }
                meta { attributes["property"] = "og:site_name"; content = "Martin Revert" }

                // Twitter Card
                meta(name = "twitter:card", content = "summary_large_image")
                meta(name = "twitter:title", content = "Martin Revert — Software Engineer & Product Builder")
                meta(name = "twitter:description", content = "Portfolio, CV interactivo y Blog técnico sobre Kotlin, Android, Java 25, arquitectura y producto.")

                // Preconnect for Google Fonts (loaded non-blocking in /gtm.js to eliminate 327ms render block)
                link(rel = "preconnect", href = "https://fonts.googleapis.com")
                link(rel = "preconnect", href = "https://fonts.gstatic.com") {
                    attributes["crossorigin"] = ""
                }

                // Deferred loader: non-blocking Google Fonts + Google Analytics 4 (skips GA4 on /admin)
                script(src = "/gtm.js") {
                    defer = true
                }

                // Vector favicon alongside /favicon.ico
                link(rel = "icon", href = "/logo.svg") {
                    attributes["type"] = "image/svg+xml"
                }

                // Custom Glassmorphism, Theme Variables & Micro-interactions
                link(rel = "stylesheet", href = "/styles.css")

                // JSON-LD Structured Data for Search Engines & AI Crawlers
                script(type = "application/ld+json") {
                    unsafe {
                        +"""
                        {
                          "@context": "https://schema.org",
                          "@graph": [
                            {
                              "@type": "Person",
                              "@id": "https://martinrevert.com.ar/#person",
                              "name": "Martin Revert",
                              "url": "https://martinrevert.com.ar/",
                              "jobTitle": "Software Engineer and Product Builder",
                              "description": "Passionate about building things. Technic, yes, but with product vision ALWAYS.",
                              "address": {
                                "@type": "PostalAddress",
                                "addressCountry": "AR"
                              },
                              "sameAs": [
                                "https://www.linkedin.com/in/martinrevert",
                                "https://github.com/martinrevert",
                                "https://stackoverflow.com/users/876001/martin-revert"
                              ],
                              "knowsAbout": ["Kotlin", "Kotlin Multiplatform", "Android", "Java", "Spring Boot", "GraalVM", "Docker", "Cloudflare", "Product Engineering"]
                            },
                            {
                              "@type": "WebSite",
                              "@id": "https://martinrevert.com.ar/#website",
                              "url": "https://martinrevert.com.ar/",
                              "name": "Martin Revert",
                              "inLanguage": "es-AR",
                              "publisher": { "@id": "https://martinrevert.com.ar/#person" }
                            }
                          ]
                        }
                        """.trimIndent()
                    }
                }
            }
        }
    }
}

kotlin {
    configAsKobwebApplication("web", includeServer = true)

    sourceSets {
        commonMain.dependencies {
            implementation(libs.kotlinx.serialization.json)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        jsMain.dependencies {
            implementation(libs.compose.runtime)
            implementation(libs.compose.html.core)
            implementation(libs.kobweb.core)
            implementation(libs.kobweb.silk)
        }
        jvmMain.dependencies {
            compileOnly(libs.kobweb.api) // Provided by Kobweb backend at runtime
            implementation("org.mariadb.jdbc:mariadb-java-client:3.5.3")
            implementation("com.zaxxer:HikariCP:6.2.1")
        }
        jvmTest.dependencies {
            implementation(libs.kobweb.api)
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
            implementation("com.h2database:h2:2.3.232")
        }
    }
}

jacoco {
    toolVersion = "0.8.14"
}

tasks.named<Test>("jvmTest") {
    extensions.configure(org.gradle.testing.jacoco.plugins.JacocoTaskExtension::class.java) {
        isIncludeNoLocationClasses = true
        excludes = listOf("jdk.internal.*")
    }
}

val jvmCoverageClassDirs = fileTree(layout.buildDirectory.dir("classes/kotlin/jvm/main")) {
    exclude(
        "**/$\$serializer.class",
        "**/*\$Companion.class",
        "**/ApisFactoryImpl*.class"
    )
}

tasks.register<JacocoReport>("jvmTestCoverageReport") {
    dependsOn("jvmTest")
    executionData.setFrom(layout.buildDirectory.file("jacoco/jvmTest.exec"))
    sourceDirectories.setFrom(files("src/commonMain/kotlin", "src/jvmMain/kotlin"))
    classDirectories.setFrom(jvmCoverageClassDirs)
    reports {
        xml.required.set(true)
        html.required.set(true)
    }
}

tasks.register<JacocoCoverageVerification>("jvmTestCoverageVerification") {
    dependsOn("jvmTestCoverageReport")
    executionData.setFrom(layout.buildDirectory.file("jacoco/jvmTest.exec"))
    sourceDirectories.setFrom(files("src/commonMain/kotlin", "src/jvmMain/kotlin"))
    classDirectories.setFrom(jvmCoverageClassDirs)
    violationRules {
        rule {
            limit {
                counter = "LINE"
                value = "COVEREDRATIO"
                minimum = "0.90".toBigDecimal()
            }
            limit {
                counter = "BRANCH"
                value = "COVEREDRATIO"
                minimum = "0.78".toBigDecimal()
            }
        }
    }
}
