plugins { application }

version = file("src/main/resources/desktop.properties").readText().trim().substringAfter("=")

providers.gradleProperty("dropletDesktopBuildDir").orNull?.let { output ->
    layout.buildDirectory.set(file(output))
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(21))
}

application {
    mainClass.set("com.eclipsevault.droplet.desktop.ModernDesktop")
    applicationName = "DropletDesktop"
}

dependencies {
    implementation(libs.libtorrent4j)
    runtimeOnly("org.libtorrent4j:libtorrent4j-windows:2.1.0-39")
    implementation("com.google.code.gson:gson:2.11.0")
    implementation("com.google.zxing:core:3.5.3")
    implementation("org.bouncycastle:bcpkix-jdk18on:1.83")
    implementation("net.java.dev.jna:jna:5.17.0")
    for (module in listOf("base", "graphics", "controls", "media", "web")) {
        implementation("org.openjfx:javafx-$module:21.0.13:win")
    }
    testImplementation(libs.junit)
}

tasks.processResources {
    from(rootProject.file("app/src/main/res/mipmap-xxxhdpi/ic_launcher.png")) { rename("ic_launcher.png", "droplet.png") }
    from(rootProject.file("licenses")) { into("licenses") }
    from(layout.projectDirectory.file("packaging/Install-RemoteService.ps1")) { into("service") }
}

tasks.register<Exec>("packageWindows") {
    group = "distribution"
    description = "Builds the per-user Windows x64 installer using JDK 21 and WiX 3."
    dependsOn(tasks.installDist)
    val tools = javaToolchains.launcherFor(java.toolchain)
    val installDir = layout.buildDirectory.dir("install/DropletDesktop/lib")
    val outputDir = layout.buildDirectory.dir("installer")
    inputs.dir(installDir)
    outputs.dir(outputDir)
    val packageVersion = project.version.toString()
    val machineInstaller = providers.gradleProperty("dropletMachineInstaller").map { it.toBoolean() }.getOrElse(false)
    inputs.property("machineInstaller", machineInstaller)
    val association = layout.projectDirectory.file("packaging/torrent.properties").asFile
    val icon = layout.projectDirectory.file("packaging/droplet.ico").asFile
    val legacyLauncher = layout.projectDirectory.file("packaging/legacy-launcher.properties").asFile
    inputs.file(association)
    inputs.file(icon)
    inputs.file(legacyLauncher)
    executable = tools.get().metadata.installationPath.file("bin/jpackage.exe").asFile.absolutePath
    args(
        "--type", "exe", "--name", "Droplet PC", "--install-dir", "DropletDesktop", "--app-version", packageVersion,
        "--input", installDir.get().asFile.absolutePath, "--dest", outputDir.get().asFile.absolutePath,
        "--main-jar", tasks.jar.get().archiveFileName.get(),
        "--main-class", application.mainClass.get(), "--vendor", "Ahmed Solah",
        "--add-modules", "java.desktop,java.net.http,jdk.httpserver,java.logging,jdk.crypto.ec,java.xml,jdk.unsupported,jdk.jsobject,java.management,java.scripting,java.naming,jdk.xml.dom",
        "--icon", icon.absolutePath, "--add-launcher", "DropletDesktop=${legacyLauncher.absolutePath}",
        "--win-menu", "--win-shortcut",
        "--file-associations", association.absolutePath,
        "--win-upgrade-uuid", "ef591570-b50d-4674-b283-c531a19c925f"
    )
    if (!machineInstaller) args("--win-per-user-install")
}
