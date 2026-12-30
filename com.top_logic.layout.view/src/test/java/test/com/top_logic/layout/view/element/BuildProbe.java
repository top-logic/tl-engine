/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.element;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.listener.Registration;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.layout.ReactStackControl;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.ChannelRefFormat;
import com.top_logic.layout.view.channel.ViewChannel;

/**
 * Element recording when it is built, which value its channel has then and which values it is told
 * later on, see {@link Built}.
 */
public class BuildProbe implements UIElement {

	/**
	 * Configuration of a {@link BuildProbe}.
	 */
	@TagName("test-build-probe")
	public interface Config extends UIElement.Config {

		/** Configuration name for {@link #getName()}. */
		String NAME = "name";

		/** Configuration name for {@link #getInput()}. */
		String INPUT = "input";

		@Override
		@ClassDefault(BuildProbe.class)
		Class<? extends UIElement> getImplementationClass();

		/**
		 * The name the probe records its build under.
		 */
		@Name(NAME)
		@Mandatory
		String getName();

		/**
		 * The channel the probe reads when it is built, and listens to until it is disposed.
		 */
		@Name(INPUT)
		@Mandatory
		@Format(ChannelRefFormat.class)
		ChannelRef getInput();
	}

	/**
	 * What a {@link BuildProbe} saw.
	 *
	 * @param name
	 *        The {@link Config#getName() name} of the probe.
	 * @param value
	 *        The value of its {@link Config#getInput() channel} when the probe was built.
	 * @param heard
	 *        The values the channel announced to the probe since.
	 * @param control
	 *        The control built by the probe.
	 */
	public record Built(String name, Object value, List<Object> heard, ReactControl control) {
		// Pure data.
	}

	/** Every {@link BuildProbe} built, in build order. */
	static final List<Built> BUILT = new ArrayList<>();

	private final Config _config;

	/**
	 * Creates a {@link BuildProbe}.
	 */
	@CalledByReflection
	public BuildProbe(InstantiationContext context, Config config) {
		_config = config;
	}

	@Override
	public IReactControl createControl(ViewContext context) {
		ViewChannel channel = context.resolveChannel(_config.getInput());
		ReactStackControl result = new ReactStackControl(context, List.of());
		Built built = new Built(_config.getName(), channel.get(), new ArrayList<>(), result);
		Registration registration =
			channel.addListener((sender, oldValue, newValue) -> built.heard().add(newValue));
		result.addCleanupAction(registration::dispose);
		BUILT.add(built);
		return result;
	}

	/**
	 * The {@link Built#name() names} of the probes built, in build order.
	 */
	static List<String> names() {
		return BUILT.stream().map(Built::name).toList();
	}

	/**
	 * The probe built last.
	 */
	static Built last() {
		return BUILT.get(BUILT.size() - 1);
	}

}
