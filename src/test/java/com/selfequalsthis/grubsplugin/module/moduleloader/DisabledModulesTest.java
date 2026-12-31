package com.selfequalsthis.grubsplugin.module.moduleloader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DisabledModulesTest {

	@TempDir
	Path parent;

	private Path folder;
	private DisabledModules disabledModules;

	@BeforeEach
	void setUp() {
		this.folder = this.parent.resolve("config").resolve("disabled-modules");
		this.disabledModules = new DisabledModules(this.folder);
	}

	@Test
	void missingFolderDisablesNothingAndIsNotCreated() throws IOException {
		assertEquals(Set.of(), this.disabledModules.read());
		assertFalse(this.disabledModules.remove("teleport"));
		assertFalse(Files.exists(this.folder));
	}

	@Test
	void addsAndRemovesEmptyFiles() throws IOException {
		assertTrue(this.disabledModules.add("teleport"));
		assertTrue(this.disabledModules.add("gameinfo"));
		assertEquals(0, Files.size(this.folder.resolve("teleport")));
		assertEquals(Set.of("teleport", "gameinfo"), this.disabledModules.read());

		assertTrue(this.disabledModules.remove("teleport"));
		assertEquals(Set.of("gameinfo"), this.disabledModules.read());
	}

	@Test
	void reportsWhenThereIsNothingToChange() throws IOException {
		this.disabledModules.add("teleport");
		assertFalse(this.disabledModules.add("teleport"));
		this.disabledModules.remove("teleport");
		assertFalse(this.disabledModules.remove("teleport"));
	}

	@Test
	void contentsDoNotMatter() throws IOException {
		Files.createDirectories(this.folder);
		Files.writeString(this.folder.resolve("teleport"), "some text");
		assertEquals(Set.of("teleport"), this.disabledModules.read());
		assertTrue(this.disabledModules.remove("teleport"));
	}

	@Test
	void unusableFolderIsAnIOException() throws IOException {
		Files.createDirectories(this.folder.getParent());
		Files.createFile(this.folder); // a file, not a folder
		assertThrows(IOException.class, this.disabledModules::read);
		assertThrows(IOException.class, () -> this.disabledModules.add("teleport"));
	}
}
