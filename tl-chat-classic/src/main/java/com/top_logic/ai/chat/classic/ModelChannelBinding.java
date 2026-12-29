/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.classic;

import java.util.Objects;

import com.top_logic.basic.Logger;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.listener.Registration;
import com.top_logic.layout.channel.ComponentChannel;
import com.top_logic.layout.react.control.overlay.DialogManager;
import com.top_logic.layout.react.control.overlay.DirtyConfirmDialogControl;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.react.window.Interaction;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.ChannelRefFormat;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.mig.html.layout.LayoutComponent;

/**
 * {@link ViewBinding} that connects the model of the classic component displaying a view with a
 * channel of that view, in both directions.
 *
 * <p>
 * A model the classic UI gives the component - a command's {@code <showComponent>}, a goto, a
 * classic channel wired to the component's model - stands on the channel at once, also while the
 * component is hidden; a value the view writes onto the channel becomes the component's model. When
 * the view is built, a model the component has already is written onto the channel; without one,
 * the channel's value becomes the model.
 * </p>
 *
 * <p>
 * The channel decides: a listener of the channel that answers a write with another value keeps that
 * value, and the component's model follows it. A view with unsaved changes asks the user before it
 * leaves what it shows, as for a command of the view, and the component keeps the model the view
 * shows until the user lets it go.
 * </p>
 */
@Label("Model on a channel")
public class ModelChannelBinding extends AbstractConfiguredInstance<ModelChannelBinding.Config>
		implements ViewBinding {

	/**
	 * Configuration options for {@link ModelChannelBinding}.
	 */
	@TagName("model-channel")
	public interface Config extends PolymorphicConfiguration<ModelChannelBinding> {

		/**
		 * @see #getChannel()
		 */
		String CHANNEL = "channel";

		/**
		 * The channel of the view that holds what the component's model is, e.g. the {@code input}
		 * channel of a {@code <chat-conversation>}.
		 */
		@Mandatory
		@Name(CHANNEL)
		@Format(ChannelRefFormat.class)
		ChannelRef getChannel();
	}

	/**
	 * Creates a {@link ModelChannelBinding} from configuration.
	 */
	public ModelChannelBinding(InstantiationContext context, Config config) {
		super(context, config);
	}

	@Override
	public Registration bind(LayoutComponent component, ViewContext context) {
		Link link = new Link(component, context, context.resolveChannel(getConfig().getChannel()));
		link.start();
		return link;
	}

	/**
	 * The connection of one component with the channel of one instance of its view.
	 */
	private static final class Link implements Registration, ComponentChannel.ChannelListener,
			ViewChannel.ChannelListener {

		private final LayoutComponent _component;

		private final ViewContext _context;

		private final ViewChannel _channel;

		/** Whether one side is being written with the value of the other. */
		private boolean _transferring;

		private boolean _active;

		Link(LayoutComponent component, ViewContext context, ViewChannel channel) {
			_component = component;
			_context = context;
			_channel = channel;
		}

		/** Aligns both sides and follows both from now on. */
		void start() {
			Object model = _component.modelChannel().get();
			if (model != null) {
				toChannel(model);
			} else {
				toModel(_channel.get());
			}
			_component.modelChannel().addListener((ComponentChannel.ChannelListener) this);
			_channel.addListener((ViewChannel.ChannelListener) this);
			_active = true;
		}

		/** The component's model changed. */
		@Override
		public void handleNewValue(ComponentChannel sender, Object oldValue, Object newValue) {
			if (_transferring) {
				return;
			}
			// A command of the classic UI does not hold the control trees.
			try (Interaction interaction = _context.getWindowRegistry().beginInteraction()) {
				if (_active) {
					toChannel(newValue);
				}
			}
		}

		/** The view wrote the channel. */
		@Override
		public void handleNewValue(ViewChannel sender, Object oldValue, Object newValue) {
			if (_transferring) {
				return;
			}
			// Read rather than taken: a listener before this one may have written the channel again.
			toModel(_channel.get());
		}

		private void toChannel(Object value) {
			if (Objects.equals(value, _channel.get())) {
				return;
			}
			_transferring = true;
			try {
				_channel.set(value);
			} catch (ChannelVetoException ex) {
				// The view shows something with unsaved changes: the component keeps what the view
				// shows, and the user decides. Continuing writes the channel, which the component's
				// model then follows.
				_transferring = false;
				toModel(_channel.get());
				DialogManager dialogs = _context.getDialogManager();
				if (dialogs == null) {
					Logger.warn("No dialog manager to ask about the unsaved changes.", ModelChannelBinding.class);
					return;
				}
				DirtyConfirmDialogControl.openDialog(_context, dialogs, ex.getDirtyHandlers(),
					ex.getContinuation(), ex.getRollback());
				return;
			} finally {
				_transferring = false;
			}
			Object held = _channel.get();
			if (!Objects.equals(held, value)) {
				// A listener of the channel answered with another value, which wins.
				toModel(held);
			}
		}

		private void toModel(Object value) {
			if (Objects.equals(value, _component.modelChannel().get())) {
				return;
			}
			_transferring = true;
			try {
				_component.setModel(value);
			} finally {
				_transferring = false;
			}
		}

		@Override
		public void dispose() {
			if (!_active) {
				return;
			}
			_active = false;
			_component.modelChannel().removeListener((ComponentChannel.ChannelListener) this);
			_channel.removeListener((ViewChannel.ChannelListener) this);
		}

		@Override
		public boolean isActive() {
			return _active;
		}
	}
}
