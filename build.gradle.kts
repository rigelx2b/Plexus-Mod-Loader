// Shared configuration lives in build-logic convention plugins (vml.java-conventions, vml.minecraft-dev).
// The root project lists the supported Minecraft versions and adds new ones (ADR-0011).
plugins {
    id("vml.minecraft-versions")
}
