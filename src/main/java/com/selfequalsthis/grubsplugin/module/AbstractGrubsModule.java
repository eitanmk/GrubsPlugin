package com.selfequalsthis.grubsplugin.module;

import java.lang.invoke.MethodHandles;
import java.lang.reflect.Method;
import java.util.ArrayList;

import org.spongepowered.api.event.Listener;

import com.selfequalsthis.grubsplugin.AbstractGrubsComponent;
import com.selfequalsthis.grubsplugin.event.AbstractGrubsEventListeners;

public abstract class AbstractGrubsModule extends AbstractGrubsComponent {

	public AbstractGrubsEventListeners eventListeners;
	
	public abstract void enable();
	public abstract void disable();

	protected void registerEventHandlers(AbstractGrubsEventListeners listeners) {
		if (listeners == null) {
			this.logger.error("Event listener class is null! Don't forget to instantiate it!");
			return;
		}

		ArrayList<String> listenerData = this.getEventListenerData(listeners);
		if (listenerData == null || listenerData.isEmpty()) {
			return;
		}
		for (String data : listenerData) {
			this.logger.debug("Listening to {}", data);
		}

		this.game.eventManager().registerListeners(this.container, listeners, MethodHandles.lookup());
	}
	
	protected void unregisterEventHandlers(AbstractGrubsEventListeners listeners) {
		ArrayList<String> listenerData = this.getEventListenerData(listeners);
		if (listenerData == null || listenerData.isEmpty()) {
			return;
		}
		for (String data : listenerData) {
			this.logger.debug("Stopped listening to {}", data);
		}

		this.game.eventManager().unregisterListeners(listeners);
	}
	
	private ArrayList<String> getEventListenerData(AbstractGrubsEventListeners listener) {
		ArrayList<String> ret = new ArrayList<>();
		Method[] methods;

		try {
			methods = listener.getClass().getDeclaredMethods();
		}
		catch (NoClassDefFoundError e) {
			this.logger.error("Failed to inspect listener class {}", listener.getClass(), e);
			return null;
		}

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
