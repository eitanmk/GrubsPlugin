package com.selfequalsthis.grubsplugin.module;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.logging.log4j.LogManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.spongepowered.configurate.ConfigurationNode;

import com.selfequalsthis.grubsplugin.GrubsPlugin;

class AbstractGrubsModuleTest {

	private static final String SAVED = "version=1\nitems { value=saved }\n";

	@TempDir
	Path folder;

	private Path file;
	private Path blocker;
	private TestModule module;

	@BeforeEach
	void setUp() {
		this.file = this.folder.resolve("test.conf");
		this.blocker = this.folder.resolve("test.conf.tmp"); // a folder with this name makes saving fail
		this.module = new TestModule(this.folder);
	}

	@Test
	void dataIsLoadedBeforeEnabling() throws IOException {
		Files.writeString(this.file, SAVED);
		this.module.start();
		assertEquals("saved", this.module.valueWhenEnabled);
	}

	@Test
	void unreadableDataPreventsEnabling() throws IOException {
		Files.writeString(this.file, "");
		assertThrows(UncheckedIOException.class, this.module::start);
		assertFalse(this.module.enabled);
		assertFalse(this.module.saveData());
		assertEquals("", Files.readString(this.file));
	}

	@Test
	void stoppingDoesNotSaveWithoutAnEarlierFailure() throws IOException {
		Files.writeString(this.file, SAVED);
		this.module.start();
		this.module.value = "changed";
		this.module.stop();
		assertEquals(SAVED, Files.readString(this.file));
	}

	@Test
	void failedSaveKeepsTheChangeForTheNextSave() throws IOException {
		this.module.start();
		this.failToSave("changed");
		assertEquals("changed", this.module.value);

		Files.delete(this.blocker);
		assertTrue(this.module.saveData());
		assertEquals("changed", this.savedValue());
	}

	@Test
	void unexpectedExceptionCountsAsFailedSave() {
		this.module.start();
		this.module.onWrite = new IllegalStateException("test");
		assertFalse(this.module.saveData());
	}

	@Test
	void stoppingSavesAfterAnEarlierFailure() throws IOException {
		this.module.start();
		this.failToSave("changed");
		Files.delete(this.blocker);
		this.module.stop();
		assertEquals("changed", this.savedValue());
	}

	@Test
	void stoppingReportsLostChanges() throws IOException {
		Files.writeString(this.file, SAVED);
		this.module.start();
		this.failToSave("changed");
		assertThrows(IllegalStateException.class, this.module::stop);
		assertFalse(this.module.enabled);
		assertEquals(SAVED, Files.readString(this.file));

		// the lost changes don't come back
		Files.delete(this.blocker);
		this.module.start();
		assertEquals("saved", this.module.value);
		this.module.stop();
		assertEquals(SAVED, Files.readString(this.file));
	}

	@Test
	void stoppingSavesEvenIfDisableThrows() throws IOException {
		this.module.start();
		this.failToSave("changed");
		Files.delete(this.blocker);
		this.module.onDisable = new IllegalStateException("test");
		assertSame(this.module.onDisable, assertThrows(IllegalStateException.class, this.module::stop));
		assertEquals("changed", this.savedValue());
	}

	private void failToSave(final String value) throws IOException {
		Files.createDirectory(this.blocker);
		this.module.value = value;
		assertFalse(this.module.saveData());
	}

	private String savedValue() {
		final TestModule other = new TestModule(this.folder);
		other.start();
		return other.value;
	}

	private static final class TestModule extends AbstractGrubsModule {

		private String value;
		private String valueWhenEnabled;
		private boolean enabled;
		private RuntimeException onWrite;
		private RuntimeException onDisable;

		private TestModule(final Path folder) {
			this.pluginRef = new GrubsPlugin(null, null, folder, null);
			this.logger = LogManager.getLogger("test");
			this.useDataFile("test.conf", 1, "items");
		}

		@Override
		public void enable() {
			this.enabled = true;
			this.valueWhenEnabled = this.value;
		}

		@Override
		public void disable() {
			this.enabled = false;
			if (this.onDisable != null) {
				throw this.onDisable;
			}
		}

		@Override
		protected void readData(final ConfigurationNode root) {
			this.value = root.node("items", "value").getString();
		}

		@Override
		protected void writeData(final ConfigurationNode root) throws IOException {
			if (this.onWrite != null) {
				throw this.onWrite;
			}
			root.node("items", "value").set(this.value);
		}
	}
}
