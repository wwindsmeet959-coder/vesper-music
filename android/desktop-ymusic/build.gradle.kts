plugins {
    kotlin("jvm")
    application
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(project(":player"))
    implementation(project(":dynamic-engine"))
    implementation(project(":mse"))
    implementation(project(":settings"))
    implementation(project(":kmpHttp:core"))
    implementation(Libs.Kotlinx.serializationJson)
    implementation(Libs.Kotlinx.coroutinesCore)
    implementation(Libs.Kotlinx.coroutinesSwing)
}

application {
    mainClass.set("com.vesper.ymusicdesktop.MainKt")
}
