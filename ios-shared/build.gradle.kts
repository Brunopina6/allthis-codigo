// App de iPhone de AllThis (Kotlin Multiplatform y Compose Multiplatform).
// Reutiliza el diseño (core-designsystem), el árbol de módulos (core-common) y los estilos del Inicio sin copiarlos:
// la tarea syncAndroidShared los toma de los módulos de Android al compilar. La app de Android no depende de este módulo.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val syncAndroidShared by tasks.registering(Sync::class) {
    into(layout.buildDirectory.dir("androidShared"))
    from("../core-designsystem/src/main/kotlin") {
        // Partes que dependen de Android: :ios-shared tiene sus propias versiones (ThemeIos.kt, ScriptFontIos.kt).
        exclude("**/theme/Theme.kt", "**/component/ScriptFont.kt", "**/component/DateTimeFields.kt")
        into("designsystem")
    }
    from("../core-common/src/main/kotlin/com/allthis/core/common/modules") { into("common/modules") }
    from("../feature-dashboard/src/main/kotlin/com/allthis/feature/dashboard") {
        include("NodeStyle.kt", "HomeDecor.kt")
        into("dashboard")
    }
}

kotlin {

    // Escritorio: solo para pruebas y capturas en Windows (no se publica).
    jvm("desktop") { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "AllThisShared"
            isStatic = true
        }
    }

    sourceSets {
        commonMain {
            kotlin.srcDir(syncAndroidShared)
            dependencies {
                implementation(compose.runtime)
                implementation(compose.foundation)
                implementation(compose.material3)
                implementation(compose.ui)
                implementation(compose.components.resources)
                implementation(libs.cmp.icons.extended)
                implementation(libs.cmp.lifecycle.runtime.compose)
                implementation(libs.cmp.ui.backhandler)
                implementation(libs.kotlinx.coroutines.core)
                implementation(libs.kotlinx.serialization.json)
                implementation(libs.kotlinx.datetime)
            }
        }
        val desktopMain by getting {
            dependencies {
                implementation(compose.desktop.currentOs)
            }
        }
        // Los mismos casos con una foto, en el PC y en el iPhone simulado. No entran en la app de un iPhone de verdad (iosArm64).
        val iosSimulatorArm64Main by getting { kotlin.srcDir("src/comprobaciones/kotlin") }
        val desktopTest by getting {
            kotlin.srcDir("src/comprobaciones/kotlin")
            dependencies {
                implementation(kotlin("test"))
                implementation(compose.desktop.uiTestJUnit4)
                implementation(libs.junit)
                // Solo en las pruebas: lector QR de referencia para comprobar el generador propio.
                implementation(libs.zxing.core)
            }
        }
    }
}

compose.resources {
    packageOfResClass = "com.allthis.ios.res"
    publicResClass = false
}

// Las 270+ pruebas de interfaz no caben en los 512 MB por defecto: con poca memoria el recolector frena la JVM y las esperas caducan.
tasks.withType<Test>().configureEach { maxHeapSize = "1536m" }

// ArquitecturaTest lee este archivo: si cambia, hay que repetir las pruebas.
tasks.withType<Test>().configureEach { inputs.file("MODULOS.txt") }
