package dev.plexusmodloader.installer;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.Properties;

/**
 * The support link of the completion dialogs. The build writes {@code plexus.sponsorUrl} of {@code gradle.properties}
 * to {@value #RESOURCE}; the release notes and the website read the same property.
 */
final class SponsorLink {

    static final String RESOURCE = "META-INF/plexusmodloader/sponsor.properties";

    private SponsorLink() {}

    /** The link packed into this installer jar; empty when the build set none or it is not an https address. */
    static Optional<URI> bundled() {
        try (InputStream input = SponsorLink.class.getClassLoader().getResourceAsStream(RESOURCE)) {
            if (input == null) {
                return Optional.empty();
            }
            Properties properties = new Properties();
            properties.load(new InputStreamReader(input, StandardCharsets.UTF_8));
            return parse(properties.getProperty("url", ""));
        } catch (IOException e) {
            // The link is optional; an unreadable resource only hides it.
            return Optional.empty();
        }
    }

    /** {@code value} as an absolute https address with a host, or empty. */
    static Optional<URI> parse(String value) {
        String trimmed = value.strip();
        if (trimmed.isEmpty()) {
            return Optional.empty();
        }
        try {
            URI uri = new URI(trimmed);
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null
                    ? Optional.of(uri)
                    : Optional.empty();
        } catch (URISyntaxException e) {
            return Optional.empty();
        }
    }
}
