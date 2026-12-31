package com.selfequalsthis.grubsplugin.module.moduleloader;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

import org.apache.logging.log4j.Logger;

import com.selfequalsthis.grubsplugin.module.AbstractGrubsModule;

/**
 * Enables and disables modules, and remembers which ones are disabled. A module that throws is logged
 * and cleaned up, and doesn't affect the others.
 */
final class ModuleManager {

	enum State {
		ENABLED,
		DISABLED,
		/** Threw while being enabled. Not saved as disabled, so it is tried again at the next start. */
		FAILED
	}

	private final Map<String, AbstractGrubsModule> modules;
	private final Map<String, State> states = new HashMap<>();
	private final ModuleSettings settings;
	private final Logger logger;

	// what the settings file should contain; can include names that don't match a module
	private final Set<String> savedAsDisabled = new TreeSet<>();

	ModuleManager(final Map<String, AbstractGrubsModule> modules, final Path settingsFile, final Logger logger) {
		this.modules = modules;
		this.settings = new ModuleSettings(settingsFile);
		this.logger = logger;
		for (final String name : modules.keySet()) {
			this.states.put(name, State.DISABLED);
		}
	}

	Set<String> names() {
		return Collections.unmodifiableSet(this.modules.keySet());
	}

	State state(final String name) {
		return this.states.get(name);
	}

	/** Enables every module that is not saved as disabled. */
	void enableAll() {
		this.savedAsDisabled.clear();
		try {
			this.savedAsDisabled.addAll(this.settings.readDisabled());
		} catch (final IOException e) {
			this.logger.error("Failed to read the disabled modules. Enabling all of them.", e);
		}

		if (!this.savedAsDisabled.isEmpty()) {
			this.logger.info("Disabled modules: {}", String.join(", ", this.savedAsDisabled));
		}
		for (final String name : this.savedAsDisabled) {
			if (!this.modules.containsKey(name)) {
				this.logger.warn("Unknown module [{}] is saved as disabled. Keeping it in the file.", name);
			}
		}

		for (final String name : this.modules.keySet()) {
			if (!this.savedAsDisabled.contains(name)) {
				this.start(name);
			}
		}
	}

	/** Disables every enabled module without saving, so the same ones are enabled at the next start. */
	void disableAll() {
		for (final String name : this.modules.keySet()) {
			if (this.states.get(name) == State.ENABLED) {
				this.stop(name);
			}
		}
	}

	/**
	 * Enables a module that is disabled or failed.
	 *
	 * @return what the module threw, if it failed
	 */
	Optional<Throwable> enable(final String name) {
		final Optional<Throwable> failure = this.start(name);
		if (this.savedAsDisabled.remove(name)) {
			this.save();
		}
		return failure;
	}

	/**
	 * Disables a module that is enabled or failed. The module is off afterwards, even if it threw.
	 *
	 * @return what the module threw, if anything
	 */
	Optional<Throwable> disable(final String name) {
		Optional<Throwable> failure = Optional.empty();
		if (this.states.get(name) == State.ENABLED) {
			failure = this.stop(name);
		} else {
			// it was already cleaned up when it failed
			this.states.put(name, State.DISABLED);
		}
		if (this.savedAsDisabled.add(name)) {
			this.save();
		}
		return failure;
	}

	private Optional<Throwable> start(final String name) {
		final AbstractGrubsModule module = this.modules.get(name);
		this.logger.info("Enabling module [{}].", name);
		try {
			module.enable();
			this.states.put(name, State.ENABLED);
			return Optional.empty();
		} catch (final RuntimeException | Error e) {
			this.logger.error("Failed to enable module [{}].", name, e);
			this.states.put(name, State.FAILED);
			// Don't call disable() here: it may save, and could overwrite good data with what was loaded so far
			module.cleanUp();
			return Optional.of(e);
		}
	}

	private Optional<Throwable> stop(final String name) {
		final AbstractGrubsModule module = this.modules.get(name);
		this.logger.info("Disabling module [{}].", name);
		this.states.put(name, State.DISABLED);
		try {
			module.disable();
			return Optional.empty();
		} catch (final RuntimeException | Error e) {
			this.logger.error("Module [{}] failed while being disabled.", name, e);
			return Optional.of(e);
		} finally {
			module.cleanUp();
		}
	}

	private void save() {
		this.logger.debug("Saving disabled modules: {}", this.savedAsDisabled);
		try {
			this.settings.writeDisabled(this.savedAsDisabled);
		} catch (final IOException e) {
			this.logger.error("Failed to save the disabled modules.", e);
		}
	}
}
