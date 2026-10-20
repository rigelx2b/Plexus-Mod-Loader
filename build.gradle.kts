// Shared configuration lives in build-logic convention plugins (poly.java-conventions, poly.minecraft-dev).
// The root project lists the supported Minecraft versions and adds new ones (ADR-0011).
plugins {
    id("poly.minecraft-versions")
}
