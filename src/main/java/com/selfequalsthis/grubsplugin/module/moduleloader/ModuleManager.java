package com.selfequalsthis.grubsplugin.module.moduleloader;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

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

	/**
	 * What came of enabling or disabling a module. Both errors can be present, because the choice is
	 * saved even if the module threw.
	 *
	 * @param alreadyDone whether the module was already enabled or disabled, so that only saving was tried
	 * @param savedChange whether what is saved had to be changed, and was
	 * @param moduleError what the module threw
	 * @param saveError why the choice couldn't be saved, so it is lost at the next start
	 */
	record Result(boolean alreadyDone, boolean savedChange,
			Optional<Throwable> moduleError, Optional<IOException> saveError) {
	}

	/** Changes what is saved, and returns whether that was necessary. */
	@FunctionalInterface
	private interface SaveAction {
		boolean run(String name) throws IOException;
	}

	private final Map<String, AbstractGrubsModule> modules;
	private final Map<String, State> states = new HashMap<>();
	private final DisabledModules disabledModules;
	private final Logger logger;

	ModuleManager(final Map<String, AbstractGrubsModule> modules, final Path disabledModulesFolder, final Logger logger) {
		this.modules = modules;
		this.disabledModules = new DisabledModules(disabledModulesFolder);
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
		Set<String> disabled = Set.of();
		try {
			disabled = this.disabledModules.read();
		} catch (final IOException e) {
			this.logger.error("Failed to read the disabled modules. Enabling all of them.", e);
		}

		if (!disabled.isEmpty()) {
			this.logger.info("Disabled modules: {}", String.join(", ", disabled));
		}
		for (final String name : disabled) {
			if (!this.modules.containsKey(name)) {
				this.logger.warn("Unknown module [{}] is saved as disabled. Leaving its file alone.", name);
			}
		}

		for (final String name : this.modules.keySet()) {
			if (!disabled.contains(name)) {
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

	/** Enables a module, unless it already is, and makes sure that it isn't saved as disabled. */
	Result enable(final String name) {
		final boolean alreadyDone = this.states.get(name) == State.ENABLED;
		final Optional<Throwable> moduleError = alreadyDone ? Optional.empty() : this.start(name);
		return this.save(name, this.disabledModules::remove, alreadyDone, moduleError);
	}

	/**
	 * Disables a module, unless it already is, and makes sure that it is saved as disabled. The module
	 * is off afterwards, even if it threw.
	 */
	Result disable(final String name) {
		final State state = this.states.get(name);
		Optional<Throwable> moduleError = Optional.empty();
		if (state == State.ENABLED) {
			final Optional<Throwable> turnOffError = this.beforeTurnedOff(name);
			final Optional<Throwable> stopError = this.stop(name);
			moduleError = turnOffError.or(() -> stopError); // both are logged
		} else {
			// a failed module was already cleaned up when it failed
			this.states.put(name, State.DISABLED);
		}
		return this.save(name, this.disabledModules::add, state == State.DISABLED, moduleError);
	}

	private Result save(final String name, final SaveAction action,
			final boolean alreadyDone, final Optional<Throwable> moduleError) {
		try {
			return new Result(alreadyDone, action.run(name), moduleError, Optional.empty());
		} catch (final IOException e) {
			this.logger.error("Failed to save whether module [{}] is disabled.", name, e);
			return new Result(alreadyDone, false, moduleError, Optional.of(e));
		}
	}

	private Optional<Throwable> start(final String name) {
		final AbstractGrubsModule module = this.modules.get(name);
		this.logger.info("Enabling module [{}].", name);
		try {
			module.start();
			this.states.put(name, State.ENABLED);
			return Optional.empty();
		} catch (final RuntimeException | Error e) {
			this.logger.error("Failed to enable module [{}].", name, e);
			this.states.put(name, State.FAILED);
			// Don't call stop() here: the module may be half enabled, and must not save anything
			module.cleanUp();
			return Optional.of(e);
		}
	}

	private Optional<Throwable> beforeTurnedOff(final String name) {
		try {
			this.modules.get(name).beforeTurnedOff();
			return Optional.empty();
		} catch (final RuntimeException | Error e) {
			this.logger.error("Module [{}] failed before being disabled.", name, e);
			return Optional.of(e);
		}
	}

	private Optional<Throwable> stop(final String name) {
		final AbstractGrubsModule module = this.modules.get(name);
		this.logger.info("Disabling module [{}].", name);
		this.states.put(name, State.DISABLED);
		try {
			module.stop();
			return Optional.empty();
		} catch (final RuntimeException | Error e) {
			this.logger.error("Module [{}] failed while being disabled.", name, e);
			return Optional.of(e);
		} finally {
			module.cleanUp();
		}
	}
}
