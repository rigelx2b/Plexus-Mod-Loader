plugins {
    id("dev.voidmodloader.mod") version "0.1.0-alpha.1"
}

group = "com.example"
version = "0.1.0"

tasks.named<dev.voidmodloader.devtools.gradle.minecraft.VerifiedGameRunTask>("worldCreateSaveTest") {
    expectedOutput.add("[my_mod] Hello from my_mod 0.1.0")
    expectedOutput.add("[my_mod] Server started")
}
