package com.selfequalsthis.grubsplugin.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.spongepowered.configurate.ConfigurationNode;

class DataFileTest {

	private static final String VALID = "version=1\nitems { old=1 }\n";

	@TempDir
	Path folder;

	private Path file;
	private Path temporaryFile;
	private DataFile data;

	@BeforeEach
	void setUp() {
		this.file = this.folder.resolve("test.conf");
		this.temporaryFile = this.folder.resolve("test.conf.tmp");
		this.data = this.newDataFile();
	}

	@Test
	void missingFileIsEmptyAndNotCreated() throws IOException {
		this.data.load(root -> assertTrue(root.empty()));
		assertFalse(Files.exists(this.file));
	}

	@Test
	void firstSaveCreatesTheFileAndItsFolder() throws IOException {
		this.file = this.folder.resolve("new/folder/test.conf");
		this.data = this.newDataFile();
		this.data.load(root -> { });
		this.data.save(root -> root.node("items", "a").set(5));
		assertEquals(5, this.load().node("items", "a").getInt());
	}

	@Test
	void readsWhatItWrote() throws IOException {
		final List<String> names = List.of("plain", "with.dot", "with space", "quo\"te", "a|||b", ".Bedrock", "\u00fcn\u00ef", "#{}=");
		final double number = 7.8874302522340916;
		this.data.load(root -> { });
		this.data.save(root -> {
			for (final String name : names) {
				root.node("items", name, "number").set(number);
				root.node("items", name, "text").set(name);
			}
		});

		final ConfigurationNode items = this.load().node("items");
		assertEquals(names.size(), items.childrenMap().size());
		for (final String name : names) {
			assertEquals(number, items.node(name, "number").raw());
			assertEquals(name, items.node(name, "text").raw());
		}
	}

	@Test
	void savedFileStartsWithAWarningForEditors() throws IOException {
		this.data.load(root -> { });
		this.data.save(root -> { });
		assertTrue(Files.readString(this.file).startsWith("# Disable the module before editing this file"));
	}

	@Test
	void saveReplacesTheContentsAndLeavesNoTemporaryFile() throws IOException {
		Files.writeString(this.file, VALID);
		Files.writeString(this.temporaryFile, "left over from an interrupted save, longer than the new contents ".repeat(20));
		this.data.load(root -> { });
		this.data.save(root -> root.node("items", "new").set(2));

		assertTrue(this.load().node("items", "old").virtual());
		assertEquals(2, this.load().node("items", "new").getInt());
		assertFalse(Files.exists(this.temporaryFile));
	}

	@ParameterizedTest
	@ValueSource(strings = {"version=1", "version=1\nitems {}", "version=1\nitems {}\nothers { a=1 }"})
	void sectionsCanBeEmptyOrMissing(final String contents) throws IOException {
		Files.writeString(this.file, contents);
		this.data.load(root -> assertTrue(root.node("items").childrenMap().isEmpty()));
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"", " \n", "# only a comment", "{}", // empty
			"version=1\nitems { a {", "version=1\nitems }", // malformed
			"items { a=1 }", "version=2", "version=0", "version=one", "version { a=1 }", // version
			"version=1\nitem { a=1 }", "version=1\nitems=5", "version=1\nitems=[1]" // sections
	})
	void unreadableFileIsNeverOverwritten(final String contents) throws IOException {
		Files.writeString(this.file, contents);
		assertThrows(IOException.class, () -> this.data.load(root -> { }));
		assertThrows(IOException.class, () -> this.data.save(root -> { }));
		assertEquals(contents, Files.readString(this.file));
	}

	@Test
	void invalidTextIsUnreadable() throws IOException {
		Files.write(this.file, "version=1 # \u00fc".getBytes(StandardCharsets.ISO_8859_1));
		assertThrows(IOException.class, () -> this.data.load(root -> { }));
	}

	@Test
	void doesNotSaveBeforeLoading() throws IOException {
		assertThrows(IOException.class, () -> this.data.save(root -> { }));
		assertFalse(Files.exists(this.file));
	}

	@Test
	void doesNotSaveIfTheReaderFailed() throws IOException {
		Files.writeString(this.file, VALID);
		this.data.load(root -> { });
		assertThrows(IllegalStateException.class, () -> this.data.load(root -> {
			throw new IllegalStateException("test");
		}));
		assertThrows(IOException.class, () -> this.data.save(root -> { }));
		assertEquals(VALID, Files.readString(this.file));
	}

	@Test
	void savesAgainOnceTheFileIsFixed() throws IOException {
		Files.writeString(this.file, "");
		assertThrows(IOException.class, () -> this.data.load(root -> { }));
		Files.writeString(this.file, VALID);
		this.data.load(root -> { });
		this.data.save(root -> root.node("items", "a").set(5));
		assertEquals(5, this.load().node("items", "a").getInt());
	}

	@Test
	void failedConversionKeepsTheOldFile() throws IOException {
		this.assertFailedSaveKeepsTheOldFile(root -> {
			root.node("items", "a").set(5);
			throw new IOException("test");
		});
		// fails while Configurate converts it to HOCON
		this.assertFailedSaveKeepsTheOldFile(root -> root.node("items", "a").raw(new Object()));
		// would be unreadable
		this.assertFailedSaveKeepsTheOldFile(root -> root.node("typo", "a").set(5));
		assertFalse(Files.exists(this.temporaryFile));
	}

	@Test
	void failedWriteKeepsTheOldFileAndCanBeRetried() throws IOException {
		Files.createDirectory(this.temporaryFile); // can't be written to
		this.assertFailedSaveKeepsTheOldFile(root -> root.node("items", "a").set(5));

		Files.delete(this.temporaryFile);
		this.data.save(root -> root.node("items", "a").set(5));
		assertEquals(5, this.load().node("items", "a").getInt());
	}

	private void assertFailedSaveKeepsTheOldFile(final DataFile.Action writer) throws IOException {
		Files.writeString(this.file, VALID);
		this.data.load(root -> { });
		assertThrows(Exception.class, () -> this.data.save(writer));
		assertEquals(VALID, Files.readString(this.file));
	}

	private DataFile newDataFile() {
		return new DataFile(this.file, 1, "items", "others");
	}

	private ConfigurationNode load() throws IOException {
		final ConfigurationNode[] loaded = new ConfigurationNode[1];
		this.newDataFile().load(root -> loaded[0] = root);
		return loaded[0];
	}
}
