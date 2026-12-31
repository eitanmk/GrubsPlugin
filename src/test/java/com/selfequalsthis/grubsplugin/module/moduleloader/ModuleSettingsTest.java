package com.selfequalsthis.grubsplugin.module.moduleloader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ModuleSettingsTest {

	@TempDir
	Path folder;

	private Path file;
	private ModuleSettings settings;

	@BeforeEach
	void setUp() {
		this.file = this.folder.resolve("modules.dat");
		this.settings = new ModuleSettings(this.file);
	}

	@Test
	void missingFileDisablesNothingAndIsNotCreated() throws IOException {
		assertEquals(Set.of(), this.settings.readDisabled());
		assertFalse(Files.exists(this.file));
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "disabled=", "disabled= , ", "modules=teleport"})
	void disablesNothing(final String content) throws IOException {
		Files.writeString(this.file, content);
		assertEquals(Set.of(), this.settings.readDisabled());
	}

	@Test
	void ignoresSpacesAndEmptyNames() throws IOException {
		Files.writeString(this.file, "disabled= teleport , ,gameinfo,");
		assertEquals(Set.of("teleport", "gameinfo"), this.settings.readDisabled());
	}

	@Test
	void readsWhatItWrote() throws IOException {
		this.settings.writeDisabled(Set.of("teleport", "gameinfo"));
		assertEquals(Set.of("teleport", "gameinfo"), this.settings.readDisabled());

		this.settings.writeDisabled(Set.of());
		assertEquals(Set.of(), this.settings.readDisabled());
	}

	@Test
	void malformedFileIsAnIOException() throws IOException {
		Files.writeString(this.file, "disabled=\\uZZZZ");
		assertThrows(IOException.class, this.settings::readDisabled);
	}
}
