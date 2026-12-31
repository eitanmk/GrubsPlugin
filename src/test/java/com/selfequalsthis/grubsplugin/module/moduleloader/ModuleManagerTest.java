package com.selfequalsthis.grubsplugin.module.moduleloader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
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

	@TempDir
	Path folder;

	private Path disabledFolder;
	private final FakeModule first = new FakeModule();
	private final FakeModule second = new FakeModule();
	private final FakeModule third = new FakeModule();
	private ModuleManager manager;

	@BeforeEach
	void setUp() {
		this.disabledFolder = this.folder.resolve("disabled-modules");
		this.manager = this.newManager();
	}

	@Test
	void enablesEverythingWithoutAFolder() {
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
		assertEquals(Optional.empty(), this.manager.disable("first").moduleError());
		this.manager.disableAll();
		assertEquals(0, this.first.disableCalls);
	}

	@Test
	void failedModuleIsNotSavedAsDisabled() throws IOException {
		this.save("first");
		this.first.onEnable = new IllegalStateException("test");
		this.manager.enableAll();

		assertSame(this.first.onEnable, this.manager.enable("first").moduleError().orElseThrow());
		assertEquals(State.FAILED, this.manager.state("first"));
		assertEquals(Set.of(), this.saved());
	}

	@Test
	void failedModuleCanBeRetried() {
		this.first.onEnable = new IllegalStateException("test");
		this.manager.enableAll();

		this.first.onEnable = null;
		assertEquals(Optional.empty(), this.manager.enable("first").moduleError());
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

		assertSame(this.first.onDisable, this.manager.disable("first").moduleError().orElseThrow());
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
		assertFalse(Files.exists(this.disabledFolder));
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
	void unreadableFolderEnablesEverything() throws IOException {
		Files.createFile(this.disabledFolder); // a file, not a folder
		this.manager.enableAll();
		this.assertStates(State.ENABLED, State.ENABLED, State.ENABLED);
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
	void reportsWhatHadToBeDone() {
		this.manager.enableAll();
		assertDone(this.manager.enable("first"), true, false);
		assertDone(this.manager.disable("first"), false, true);
		assertDone(this.manager.disable("first"), true, false);
		assertDone(this.manager.enable("first"), false, true);
		assertEquals(1, this.first.disableCalls);
		assertEquals(2, this.first.enableCalls);
	}

	@Test
	void disablingWorksWithoutSavingAndCanBeSavedLater() throws IOException {
		this.manager.enableAll();
		Files.createFile(this.disabledFolder); // so that no file can be created in it
		assertTrue(this.manager.disable("first").saveError().isPresent());
		assertEquals(State.DISABLED, this.manager.state("first"));
		assertTrue(this.manager.disable("first").saveError().isPresent());

		Files.delete(this.disabledFolder);
		assertDone(this.manager.disable("first"), true, true);
		assertEquals(Set.of("first"), this.saved());
		assertEquals(1, this.first.disableCalls);
	}

	@Test
	void enablingWorksWithoutSavingAndCanBeSavedLater() throws IOException {
		final Path blocker = this.preventDeleting("first");
		this.manager.enableAll();
		this.assertStates(State.DISABLED, State.ENABLED, State.ENABLED);
		assertTrue(this.manager.enable("first").saveError().isPresent());
		assertEquals(State.ENABLED, this.manager.state("first"));
		assertTrue(this.manager.enable("first").saveError().isPresent());

		Files.delete(blocker);
		assertDone(this.manager.enable("first"), true, true);
		assertEquals(Set.of(), this.saved());
		assertEquals(1, this.first.enableCalls);
	}

	@Test
	void reportsBothErrorsWhenDisabling() throws IOException {
		this.manager.enableAll();
		Files.createFile(this.disabledFolder);
		this.first.onDisable = new IllegalStateException("test");
		final ModuleManager.Result result = this.manager.disable("first");
		assertSame(this.first.onDisable, result.moduleError().orElseThrow());
		assertTrue(result.saveError().isPresent());
		assertEquals(State.DISABLED, this.manager.state("first"));
	}

	@Test
	void reportsBothErrorsWhenEnabling() throws IOException {
		this.preventDeleting("first");
		this.manager.enableAll();
		this.first.onEnable = new IllegalStateException("test");
		final ModuleManager.Result result = this.manager.enable("first");
		assertSame(this.first.onEnable, result.moduleError().orElseThrow());
		assertTrue(result.saveError().isPresent());
		assertEquals(State.FAILED, this.manager.state("first"));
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
		assertEquals(Optional.empty(), this.manager.enable("second").moduleError());
		assertEquals(State.ENABLED, this.manager.state("second"));
	}

	@Test
	void onlyTurningAModuleOffCallsBeforeTurnedOff() {
		this.manager.enableAll();
		this.manager.disable("first");
		this.manager.disable("first"); // already off
		this.manager.disableAll();
		assertEquals(List.of("beforeTurnedOff", "disable"), this.first.stopCalls);
		assertEquals(List.of("disable"), this.second.stopCalls);
	}

	@Test
	void moduleThatThrowsBeforeBeingTurnedOffIsStillStopped() throws IOException {
		this.manager.enableAll();
		this.first.onBeforeTurnedOff = new IllegalStateException("test");
		this.first.onDisable = new IllegalStateException("also");

		assertSame(this.first.onBeforeTurnedOff, this.manager.disable("first").moduleError().orElseThrow());
		assertEquals(1, this.first.disableCalls);
		assertEquals(State.DISABLED, this.manager.state("first"));
		assertEquals(Set.of("first"), this.saved());
	}

	private ModuleManager newManager() {
		final Map<String, AbstractGrubsModule> modules = new LinkedHashMap<>();
		modules.put("first", this.first);
		modules.put("second", this.second);
		modules.put("third", this.third);
		return new ModuleManager(modules, this.disabledFolder,LogManager.getLogger("test"));
	}

	private void assertStates(final State... expected) {
		assertEquals(List.of(expected), List.of(
				this.manager.state("first"), this.manager.state("second"), this.manager.state("third")));
	}

	private void save(final String... names) throws IOException {
		for (final String name : names) {
			new DisabledModules(this.disabledFolder).add(name);
		}
	}

	private Set<String> saved() throws IOException {
		return new DisabledModules(this.disabledFolder).read();
	}

	// A folder counts as disabled too, and can't be deleted while there is something in it. Returns that file.
	private Path preventDeleting(final String name) throws IOException {
		return Files.createFile(Files.createDirectories(this.disabledFolder.resolve(name)).resolve("blocker"));
	}

	private static void assertDone(final ModuleManager.Result result, final boolean alreadyDone, final boolean savedChange) {
		assertEquals(new ModuleManager.Result(alreadyDone, savedChange, Optional.empty(), Optional.empty()), result);
	}

	private static final class FakeModule extends AbstractGrubsModule {

		private Throwable onEnable;
		private Throwable onDisable;
		private Throwable onBeforeTurnedOff;
		private final List<String> stopCalls = new ArrayList<>();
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
		public void beforeTurnedOff() {
			this.stopCalls.add("beforeTurnedOff");
			throwIfSet(this.onBeforeTurnedOff);
		}

		@Override
		public void disable() {
			this.stopCalls.add("disable");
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
