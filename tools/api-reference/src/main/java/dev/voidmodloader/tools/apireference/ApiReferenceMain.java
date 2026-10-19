package dev.voidmodloader.tools.apireference;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.tools.DocumentationTool;
import javax.tools.StandardJavaFileManager;
import javax.tools.StandardLocation;
import javax.tools.ToolProvider;

/**
 * Writes the API reference: {@code ApiReferenceMain <output directory> <source root>...} runs
 * {@link MarkdownDoclet} over every {@code dev.voidmodloader.api} package in the source roots.
 */
public final class ApiReferenceMain {

    private ApiReferenceMain() {}

    public static void main(String[] args) throws IOException {
        if (args.length < 2) {
            throw new IllegalArgumentException("Usage: ApiReferenceMain <output directory> <source root>...");
        }
        System.setProperty(MarkdownDoclet.OUTPUT_PROPERTY, args[0]);
        List<Path> sourceRoots = Arrays.stream(args, 1, args.length).map(Path::of).toList();
        DocumentationTool tool = ToolProvider.getSystemDocumentationTool();
        try (StandardJavaFileManager files = tool.getStandardFileManager(null, null, StandardCharsets.UTF_8)) {
            files.setLocationFromPaths(StandardLocation.SOURCE_PATH, sourceRoots);
            List<String> options = new ArrayList<>(
                    List.of("-encoding", "UTF-8", "-quiet", "-subpackages", "dev.voidmodloader.api"));
            boolean ok = tool.getTask(null, files, null, MarkdownDoclet.class, options, null)
                    .call();
            if (!ok) {
                throw new IllegalStateException("The API reference doclet failed; see the messages above");
            }
        }
    }
}
