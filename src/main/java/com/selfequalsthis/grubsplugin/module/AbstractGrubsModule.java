package com.selfequalsthis.grubsplugin.module;

import java.lang.invoke.MethodHandles;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.spongepowered.api.event.Listener;

import com.selfequalsthis.grubsplugin.AbstractGrubsComponent;
import com.selfequalsthis.grubsplugin.event.AbstractGrubsEventListeners;

public abstract class AbstractGrubsModule extends AbstractGrubsComponent {

	// what cleanUp() still has to unregister
	private final List<AbstractGrubsEventListeners> registeredListeners = new ArrayList<>();

	public abstract void enable();
	public abstract void disable();

	/**
	 * Unregisters the commands and listeners that are still registered, in case the module threw while
	 * being enabled or disabled. Never saves anything.
	 */
	public final void cleanUp() {
		if (this.commandsActive) {
			try {
				this.unregisterCommands(this.commandHandlers);
			} catch (final RuntimeException | Error e) {
				this.logger.error("Failed to clean up commands", e);
			}
		}

		for (final AbstractGrubsEventListeners listeners : List.copyOf(this.registeredListeners)) {
			try {
				this.unregisterEventHandlers(listeners);
			} catch (final RuntimeException | Error e) {
				this.logger.error("Failed to clean up listeners {}", listeners.getClass(), e);
			}
		}
	}

	protected void registerEventHandlers(AbstractGrubsEventListeners listeners) {
		Objects.requireNonNull(listeners, "Event listener class is null! Don't forget to instantiate it!");

		ArrayList<String> listenerData = this.getEventListenerData(listeners);
		if (listenerData.isEmpty()) {
			return;
		}
		for (String data : listenerData) {
			this.logger.debug("Listening to {}", data);
		}

		this.registeredListeners.add(listeners);
		this.game.eventManager().registerListeners(this.container, listeners, MethodHandles.lookup());
	}
	
	protected void unregisterEventHandlers(AbstractGrubsEventListeners listeners) {
		ArrayList<String> listenerData = this.getEventListenerData(listeners);
		if (listenerData.isEmpty()) {
			return;
		}
		for (String data : listenerData) {
			this.logger.debug("Stopped listening to {}", data);
		}

		this.game.eventManager().unregisterListeners(listeners);
		this.registeredListeners.remove(listeners);
	}
	
	private ArrayList<String> getEventListenerData(AbstractGrubsEventListeners listener) {
		ArrayList<String> ret = new ArrayList<>();
		// throws NoClassDefFoundError if a class the listeners use is missing, so that the module counts as failed
		Method[] methods = listener.getClass().getDeclaredMethods();

        for (Method method : methods) {
            Listener eh = method.getAnnotation(Listener.class);
            if (eh == null) continue;
            Class<?> checkClass = method.getParameterTypes()[0];
            String eventClassName = checkClass.getName();
            String eventType = eventClassName.substring(eventClassName.lastIndexOf(".") + 1);
            ret.add(eventType);
        }

		return ret;
	}
}
