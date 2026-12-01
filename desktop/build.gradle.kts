plugins { application }

version = file("src/main/resources/desktop.properties").readText().trim().substringAfter("=")

providers.gradleProperty("dropletDesktopBuildDir").orNull?.let { output ->
    layout.buildDirectory.set(file(output))
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(21))
}

application {
    mainClass.set("com.eclipsevault.droplet.desktop.DropletDesktop")
    applicationName = "DropletDesktop"
}

dependencies {
    implementation(libs.libtorrent4j)
    runtimeOnly("org.libtorrent4j:libtorrent4j-windows:2.1.0-39")
    implementation("com.google.code.gson:gson:2.11.0")
    implementation("com.google.zxing:core:3.5.3")
    implementation("org.bouncycastle:bcpkix-jdk18on:1.83")
    implementation("net.java.dev.jna:jna:5.17.0")
    implementation("com.formdev:flatlaf:3.7")
    testImplementation(libs.junit)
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
    val association = layout.projectDirectory.file("packaging/torrent.properties").asFile
    inputs.file(association)
    executable = tools.get().metadata.installationPath.file("bin/jpackage.exe").asFile.absolutePath
    args(
        "--type", "exe", "--name", "DropletDesktop", "--app-version", packageVersion,
        "--input", installDir.get().asFile.absolutePath, "--dest", outputDir.get().asFile.absolutePath,
        "--main-jar", tasks.jar.get().archiveFileName.get(),
        "--main-class", application.mainClass.get(), "--vendor", "Ahmed Solah",
        "--add-modules", "java.desktop,java.net.http,jdk.httpserver,java.logging,jdk.crypto.ec,java.xml,jdk.unsupported",
        "--win-per-user-install", "--win-menu", "--win-shortcut",
        "--file-associations", association.absolutePath,
        "--win-upgrade-uuid", "ef591570-b50d-4674-b283-c531a19c925f"
    )
}
