package dev.voidmodloader.runtime.metadata;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class ModMetadataReaderTest {

    private static final String VALID = """
            {
              "schemaVersion": 1,
              "id": "example_copper_tools",
              "version": "1.0.0",
              "name": "Example Copper Tools",
              "environment": "both",
              "minecraft": ["26.2"],
              "entrypoints": {
                "common": ["com.example.copper.ExampleMod"],
                "client": ["com.example.copper.client.ExampleClientMod"]
              },
              "depends": { "vml": ">=0.1.0 <0.2.0" },
              "conflicts": [],
              "provides": [],
              "replacesSystems": [],
              "transforms": []
            }
            """;

    private final ModMetadataReader reader = new ModMetadataReader();

    @Test
    void readsTheDesignDocumentExample() {
        ModMetadataReader.Result result = reader.read(VALID);

        assertEquals(List.of(), result.problems());
        ModMetadata metadata = result.metadata().orElseThrow();
        assertEquals("example_copper_tools", metadata.id().value());
        assertEquals("1.0.0", metadata.version().toString());
        assertEquals(ModEnvironment.BOTH, metadata.environment());
        assertEquals(
                List.of("com.example.copper.ExampleMod"), metadata.entrypoints().common());
        assertEquals(
                List.of("com.example.copper.client.ExampleClientMod"),
                metadata.entrypoints().client());
        assertEquals(">=0.1.0 <0.2.0", metadata.depends().get("vml").toString());
    }

    @Test
    void reportsEveryProblemAtOnce() {
        ModMetadataReader.Result result = reader.read("""
                {
                  "schemaVersion": 1,
                  "id": "Bad-Id",
                  "version": "1.0",
                  "environment": "everywhere",
                  "minecraft": ["26.2"],
                  "entrypoints": { "common": ["not a class"], "launcher": [] },
                  "depends": { "vml": "~1.0" }
                }
                """);

        assertTrue(result.metadata().isEmpty());
        assertEquals(
                List.of(
                        MetadataProblemCode.INVALID_MOD_ID,
                        MetadataProblemCode.INVALID_VERSION,
                        MetadataProblemCode.MISSING_FIELD,
                        MetadataProblemCode.INVALID_ENVIRONMENT,
                        MetadataProblemCode.INVALID_ENTRYPOINT,
                        MetadataProblemCode.INVALID_ENTRYPOINT,
                        MetadataProblemCode.INVALID_VERSION_RANGE),
                result.problems().stream().map(MetadataProblem::code).toList());
    }

    @Test
    void rejectsUnsupportedSchemaVersion() {
        ModMetadataReader.Result result = reader.read(VALID.replace("\"schemaVersion\": 1", "\"schemaVersion\": 2"));

        assertTrue(result.metadata().isEmpty());
        assertEquals(
                MetadataProblemCode.UNSUPPORTED_SCHEMA_VERSION,
                result.problems().getFirst().code());
    }

    @Test
    void rejectsInvalidJson() {
        ModMetadataReader.Result result = reader.read("{ \"id\": ");

        assertEquals(
                MetadataProblemCode.INVALID_JSON, result.problems().getFirst().code());
    }

    @Test
    void rejectsDeclarationsThatThisVersionCannotHonourInsteadOfIgnoringThem() {
        ModMetadataReader.Result result = reader.read(
                VALID.replace("\"transforms\": []", "\"transforms\": [{\"target\": \"net/minecraft/Foo\"}]"));

        assertTrue(result.metadata().isEmpty());
        MetadataProblem problem = result.problems().getFirst();
        assertEquals(MetadataProblemCode.FEATURE_NOT_SUPPORTED_YET, problem.code());
        assertEquals("$.transforms", problem.field());
    }

    @Test
    void readsSystemReplacementsWhenTheCapabilityIsRequested() {
        ModMetadataReader.Result result = reader.read(VALID.replace(
                "\"replacesSystems\": []",
                "\"capabilities\": [\"system.provider.replace\"], \"replacesSystems\": [{\"system\": "
                        + "\"vml:game_brand\", \"provider\": \"com.example.Brand\", \"override\": true}]"));

        assertEquals(List.of(), result.problems());
        assertEquals(
                List.of(new SystemReplacementDeclaration("vml:game_brand", "com.example.Brand", true)),
                result.metadata().orElseThrow().replacesSystems());
    }

    @Test
    void systemReplacementsRequireTheReplaceCapability() {
        ModMetadataReader.Result result = reader.read(VALID.replace(
                "\"replacesSystems\": []",
                "\"replacesSystems\": [{\"system\": \"vml:game_brand\", \"provider\": \"com.example.Brand\"}]"));

        assertTrue(result.metadata().isEmpty());
        assertEquals(
                MetadataProblemCode.MISSING_CAPABILITY,
                result.problems().getFirst().code());
    }

    @Test
    void invalidSystemReplacementEntriesAreRejected() {
        ModMetadataReader.Result result = reader.read(VALID.replace(
                "\"replacesSystems\": []",
                "\"capabilities\": [\"system.provider.replace\"], \"replacesSystems\": [{\"system\": "
                        + "\"Game Brand\", \"provider\": \"com.example.Brand\"}, {\"provider\": \"x.Y\"}]"));

        assertEquals(
                List.of(MetadataProblemCode.INVALID_SYSTEM_REPLACEMENT, MetadataProblemCode.MISSING_FIELD),
                result.problems().stream().map(MetadataProblem::code).toList());
    }

    @Test
    void unknownCapabilitiesAreWarnings() {
        ModMetadataReader.Result result =
                reader.read(VALID.replace("\"conflicts\": []", "\"capabilities\": [\"teleport.everything\"]"));

        assertTrue(result.metadata().isPresent());
        assertEquals(
                MetadataProblemCode.UNKNOWN_CAPABILITY,
                result.problems().getFirst().code());
    }

    @Test
    void unknownFieldsAreWarningsNotErrors() {
        ModMetadataReader.Result result = reader.read(VALID.replace("\"conflicts\": []", "\"homepage\": \"x\""));

        assertTrue(result.metadata().isPresent());
        assertEquals(
                MetadataProblemCode.UNKNOWN_FIELD, result.problems().getFirst().code());
    }
}
