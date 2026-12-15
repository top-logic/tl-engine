/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.version;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.version.Version;
import com.top_logic.basic.version.model.VersionInfo;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.common.TextTone;
import com.top_logic.layout.react.control.common.TextVariant;
import com.top_logic.layout.react.control.layout.ReactStackControl;
import com.top_logic.layout.react.control.layout.ReactStackControl.StackAlign;
import com.top_logic.layout.react.control.layout.ReactStackControl.StackDirection;
import com.top_logic.layout.react.control.layout.ReactStackControl.StackGap;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.util.Resources;

/**
 * Name, version, description, manufacturer and licenses of the application.
 *
 * <p>
 * Heads the display with the {@link com.top_logic.layout.I18NConstants#APPLICATION_TITLE title of
 * the application} - the name its windows carry - followed by the version number. The rest comes
 * from the {@link Version#getApplicationVersion() version of the application} as the build wrote it
 * into its version data, taken from the <code>version</code>, <code>description</code>,
 * <code>organization</code> and <code>licenses</code> of the project model of the application: the
 * description below the heading, then the manufacturer linked to its home page and the licenses
 * linked to their texts, see {@link VersionDisplay}. The version is the version number alone,
 * without the time of the build.
 * </p>
 *
 * <p>
 * An application built without version data shows its title and a message saying that there is
 * no version data.
 * </p>
 *
 * <pre>
 * &lt;child class="com.top_logic.layout.view.version.ApplicationInfo"/&gt;
 * </pre>
 */
public class ApplicationInfo implements UIElement {

	/**
	 * Configuration for {@link ApplicationInfo}.
	 */
	public interface Config extends UIElement.Config {

		@Override
		@ClassDefault(ApplicationInfo.class)
		Class<? extends UIElement> getImplementationClass();
	}

	private final String _cssClass;

	/**
	 * Creates a new {@link ApplicationInfo} from configuration.
	 */
	@CalledByReflection
	public ApplicationInfo(InstantiationContext context, Config config) {
		_cssClass = config.getCssClass();
	}

	@Override
	public IReactControl createControl(ViewContext context) {
		ReactStackControl control = createControl(context, Version.getApplicationVersion());
		control.setCssClass(_cssClass);
		return control;
	}

	/**
	 * The display of the given version.
	 */
	public static ReactStackControl createControl(ReactContext context, Version version) {
		return new ReactStackControl(context, StackDirection.COLUMN, StackGap.DEFAULT, StackAlign.STRETCH, false,
			parts(context, version));
	}

	/**
	 * The parts the display of the given version shows one below the other: the heading, the
	 * description, the manufacturer and the licenses; without version data the heading and the
	 * message that there is none.
	 */
	public static List<ReactControl> parts(ReactContext context, Version version) {
		Resources resources = Resources.getInstance();
		String application = resources.getString(com.top_logic.layout.I18NConstants.APPLICATION_TITLE);
		List<ReactControl> parts = new ArrayList<>();
		parts.add(text(context, title(application, version), TextVariant.HEADING_MD, TextTone.PRIMARY));
		if (!version.hasVersionData()) {
			parts.add(text(context, resources.getString(I18NConstants.NO_VERSION_DATA),
				TextVariant.BODY, TextTone.HELPER));
		} else {
			VersionInfo info = version.getInfo();
			String description = info.getDescription();
			if (description != null && !description.isBlank()) {
				parts.add(text(context, description.trim(), TextVariant.BODY, TextTone.PRIMARY));
			}

			parts.add(property(context, I18NConstants.ORGANIZATION, VersionDisplay.organizationLink(context, info)));
			if (!info.getLicenses().isEmpty()) {
				parts.add(property(context, I18NConstants.LICENSE, VersionDisplay.licenseLinks(context, info)));
			}
		}
		return parts;
	}

	/**
	 * The given title of the application followed by the version number of the given version, the
	 * title alone for a version without {@link Version#hasVersionData() version data}.
	 */
	public static String title(String application, Version version) {
		if (!version.hasVersionData()) {
			return application;
		}
		return application + " " + version.getVersionString();
	}

	private static ReactControl property(ReactContext context, ResKey label, ReactControl value) {
		ReactTextControl name =
			text(context, Resources.getInstance().getString(label), TextVariant.LABEL, TextTone.SECONDARY);
		return new ReactStackControl(context, StackDirection.ROW, StackGap.COMPACT, StackAlign.CENTER, true,
			List.of(name, value));
	}

	private static ReactTextControl text(ReactContext context, String text, TextVariant variant, TextTone tone) {
		ReactTextControl control = new ReactTextControl(context, text);
		control.setVariant(variant);
		control.setTone(tone);
		return control;
	}

}
