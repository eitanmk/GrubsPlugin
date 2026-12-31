package com.selfequalsthis.grubsplugin.module.moduleloader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.apache.logging.log4j.LogManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.spongepowered.configurate.ConfigurationNode;

import com.selfequalsthis.grubsplugin.GrubsPlugin;
import com.selfequalsthis.grubsplugin.module.AbstractGrubsModule;
import com.selfequalsthis.grubsplugin.module.moduleloader.ModuleManager.State;

class ModuleManagerTest {

	private static final String MALFORMED = "disabled=\\uZZZZ";

	@TempDir
	Path folder;

	private Path file;
	private final FakeModule first = new FakeModule();
	private final FakeModule second = new FakeModule();
	private final FakeModule third = new FakeModule();
	private ModuleManager manager;

	@BeforeEach
	void setUp() {
		this.file = this.folder.resolve("modules.dat");
		this.manager = this.newManager();
	}

	@Test
	void enablesEverythingWithoutAFile() {
		this.manager.enableAll();
		this.assertStates(State.ENABLED, State.ENABLED, State.ENABLED);
	}

	@Test
	void doesNotEnableDisabledModules() throws IOException {
		this.save("second");
		this.manager.enableAll();
		this.assertStates(State.ENABLED, State.DISABLED, State.ENABLED);
		assertEquals(0, this.second.enableCalls);
	}

	@Test
	void failedModuleDoesNotStopTheOthers() {
		this.second.onEnable = new IllegalStateException("test");
		this.manager.enableAll();
		this.assertStates(State.ENABLED, State.FAILED, State.ENABLED);
	}

	@Test
	void missingClassCountsAsFailed() {
		this.first.onEnable = new NoClassDefFoundError("test");
		this.manager.enableAll();
		this.assertStates(State.FAILED, State.ENABLED, State.ENABLED);
	}

	@Test
	void missingListenerCountsAsFailed() {
		this.first.registerNullListener = true;
		this.manager.enableAll();
		this.assertStates(State.FAILED, State.ENABLED, State.ENABLED);
	}

	@Test
	void failedModuleIsNeverDisabledItself() {
		this.first.onEnable = new IllegalStateException("test");
		this.manager.enableAll();
		assertEquals(Optional.empty(), this.manager.disable("first"));
		this.manager.disableAll();
		assertEquals(0, this.first.disableCalls);
	}

	@Test
	void failedModuleIsNotSavedAsDisabled() throws IOException {
		this.save("first");
		this.first.onEnable = new IllegalStateException("test");
		this.manager.enableAll();

		assertSame(this.first.onEnable, this.manager.enable("first").orElseThrow());
		assertEquals(State.FAILED, this.manager.state("first"));
		assertEquals(Set.of(), this.saved());
	}

	@Test
	void failedModuleCanBeRetried() {
		this.first.onEnable = new IllegalStateException("test");
		this.manager.enableAll();

		this.first.onEnable = null;
		assertEquals(Optional.empty(), this.manager.enable("first"));
		assertEquals(State.ENABLED, this.manager.state("first"));
	}

	@Test
	void failedModuleCanBeDisabled() throws IOException {
		this.first.onEnable = new IllegalStateException("test");
		this.manager.enableAll();

		this.manager.disable("first");
		assertEquals(State.DISABLED, this.manager.state("first"));
		assertEquals(Set.of("first"), this.saved());
	}

	@Test
	void moduleThatThrowsWhileStoppingIsDisabledAndSaved() throws IOException {
		this.manager.enableAll();
		this.first.onDisable = new IllegalStateException("test");

		assertSame(this.first.onDisable, this.manager.disable("first").orElseThrow());
		assertEquals(State.DISABLED, this.manager.state("first"));
		assertEquals(Set.of("first"), this.saved());
	}

	@Test
	void shutdownStopsEveryModuleAndSavesNothing() {
		this.manager.enableAll();
		this.first.onDisable = new IllegalStateException("test");
		this.manager.disableAll();

		for (final FakeModule module : List.of(this.first, this.second, this.third)) {
			assertEquals(1, module.disableCalls);
		}
		assertFalse(Files.exists(this.file));
	}

	@Test
	void choicesSurviveARestart() {
		this.manager.enableAll();
		this.manager.disable("first");
		this.manager.disable("second");
		this.manager.enable("first");
		this.manager.disableAll();

		this.manager = this.newManager();
		this.manager.enableAll();
		this.assertStates(State.ENABLED, State.DISABLED, State.ENABLED);
	}

	@Test
	void unreadableFileEnablesEverythingAndIsOnlyOverwrittenByAChange() throws IOException {
		Files.writeString(this.file, MALFORMED);
		this.first.onEnable = new IllegalStateException("test");
		this.manager.enableAll();
		this.assertStates(State.FAILED, State.ENABLED, State.ENABLED);

		this.manager.enable("first"); // trying again changes nothing in the file
		this.manager.disableAll();
		assertEquals(MALFORMED, Files.readString(this.file));

		this.manager.enableAll();
		this.manager.disable("second");
		assertEquals(Set.of("second"), this.saved());
	}

	@Test
	void unknownNamesAreKept() throws IOException {
		this.save("missing", "second");
		this.manager.enableAll();
		this.manager.enable("second");
		this.manager.disable("first");
		assertEquals(Set.of("missing", "first"), this.saved());
	}

	@Test
	void failedSaveStillChangesTheModule() throws IOException {
		this.manager.enableAll();
		Files.createDirectory(this.file); // can't be written to
		this.manager.disable("first");
		assertEquals(State.DISABLED, this.manager.state("first"));
		assertTrue(Files.isDirectory(this.file));
	}

	@Test
	void moduleWithUnreadableDataFailsWithoutBeingEnabled() throws IOException {
		final Path data = this.folder.resolve("second.conf");
		Files.writeString(data, "");
		this.second.useTestDataFile(this.folder);
		this.manager.enableAll();
		this.assertStates(State.ENABLED, State.FAILED, State.ENABLED);
		assertEquals(0, this.second.enableCalls);

		this.manager.disableAll();
		assertEquals("", Files.readString(data));

		Files.writeString(data, "version=1");
		assertEquals(Optional.empty(), this.manager.enable("second"));
		assertEquals(State.ENABLED, this.manager.state("second"));
	}

	private ModuleManager newManager() {
		final Map<String, AbstractGrubsModule> modules = new LinkedHashMap<>();
		modules.put("first", this.first);
		modules.put("second", this.second);
		modules.put("third", this.third);
		return new ModuleManager(modules, this.file, LogManager.getLogger("test"));
	}

	private void assertStates(final State... expected) {
		assertEquals(List.of(expected), List.of(
				this.manager.state("first"), this.manager.state("second"), this.manager.state("third")));
	}

	private void save(final String... names) throws IOException {
		new ModuleSettings(this.file).writeDisabled(List.of(names));
	}

	private Set<String> saved() throws IOException {
		return new ModuleSettings(this.file).readDisabled();
	}

	private static final class FakeModule extends AbstractGrubsModule {

		private Throwable onEnable;
		private Throwable onDisable;
		private boolean registerNullListener;
		private int enableCalls;
		private int disableCalls;

		private void useTestDataFile(final Path folder) {
			this.pluginRef = new GrubsPlugin(null, null, folder, null);
			this.useDataFile("second.conf", 1);
		}

		@Override
		protected void readData(final ConfigurationNode root) {
			// nothing to read
		}

		@Override
		public void enable() {
			this.enableCalls++;
			if (this.registerNullListener) {
				this.registerEventHandlers(null);
			}
			throwIfSet(this.onEnable);
		}

		@Override
		public void disable() {
			this.disableCalls++;
			throwIfSet(this.onDisable);
		}

		private static void throwIfSet(final Throwable failure) {
			if (failure instanceof final RuntimeException e) {
				throw e;
			}
			if (failure instanceof final Error e) {
				throw e;
			}
		}
	}
}
