package com.selfequalsthis.grubsplugin.module.moduleloader;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;

/**
 * Reads and writes the file that lists the disabled modules. Has no Sponge types, so it can be
 * tested without a running server.
 */
final class ModuleSettings {

	private static final String DISABLED_KEY = "disabled";

	private final Path file;

	ModuleSettings(final Path file) {
		this.file = file;
	}

	/**
	 * @return the names in the file, including any that don't match a module; empty if there is no file yet
	 * @throws IOException if the file can't be read or is malformed
	 */
	Set<String> readDisabled() throws IOException {
		final Set<String> disabled = new TreeSet<>();
		if (Files.notExists(this.file)) {
			return disabled;
		}

		final Properties settings = new Properties();
		try (InputStream in = Files.newInputStream(this.file)) {
			settings.load(in);
		} catch (final IllegalArgumentException e) {
			// thrown for a malformed unicode escape
			throw new IOException("Malformed file " + this.file, e);
		}

		for (final String name : settings.getProperty(DISABLED_KEY, "").split(",")) {
			if (!name.isBlank()) {
				disabled.add(name.trim());
			}
		}
		return disabled;
	}

	void writeDisabled(final Collection<String> disabled) throws IOException {
		final Properties settings = new Properties();
		settings.setProperty(DISABLED_KEY, String.join(",", disabled));
		try (OutputStream out = Files.newOutputStream(this.file)) {
			settings.store(out, "Modules that are not enabled on startup");
		}
	}
}
