plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
}

// Opcional: si se define la variable de entorno RECOPILA_BUILD_DIR, los artefactos
// de compilación se generan fuera de la carpeta del proyecto (útil cuando el
// proyecto vive en una carpeta sincronizada como OneDrive).
System.getenv("RECOPILA_BUILD_DIR")?.takeIf { it.isNotBlank() }?.let { externalDir ->
    allprojects {
        layout.buildDirectory.set(file("$externalDir/${project.name}"))
    }
}
