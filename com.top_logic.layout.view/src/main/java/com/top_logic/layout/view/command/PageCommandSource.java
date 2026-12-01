/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.DefaultContainer;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.TreeProperty;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.layout.form.values.edit.AllInAppImplementations;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.react.control.overlay.MenuPage;
import com.top_logic.layout.view.ViewContext;

/**
 * A page of a menu: the {@link #getSources() sources} it contains are shown behind one row of the
 * menu that names the choice in force, instead of in the first level.
 *
 * <p>
 * The row carries the {@link #getLabel() title} and the {@link #getImage() icon} of the page. Opening the row shows the entries of
 * the sources, each headed by its own label unless the page has a single source - the title names
 * it already. A page whose sources offer nothing is left out with its row.
 * </p>
 *
 * <p>
 * A page carries only choices - alternatives and switches. Choosing an entry of a page leaves the
 * menu open, so that the page shows the choice in force; a command that opens something (a dialog,
 * another menu) belongs on the first level, where choosing it closes the menu.
 * </p>
 *
 * <pre>
 * &lt;command-sources&gt;
 *   &lt;page&gt;
 *     &lt;label&gt;&lt;en&gt;Appearance&lt;/en&gt;&lt;de&gt;Darstellung&lt;/de&gt;&lt;/label&gt;
 *     &lt;density-commands/&gt;
 *     &lt;table-view-commands/&gt;
 *   &lt;/page&gt;
 * &lt;/command-sources&gt;
 * </pre>
 *
 * @implNote A menu draws the page through {@link MenuPage}: it asks for the {@link #getSources()}
 *           and contributes each of them to the same page, so {@link #getCommands(ViewContext)}
 *           serves only the users of a source outside a menu.
 */
@InApp
public class PageCommandSource implements ViewCommandSource {

	/**
	 * Configuration for {@link PageCommandSource}.
	 */
	@TagName("page")
	public interface Config extends ViewCommandSource.Config<PageCommandSource> {

		/** Configuration name for {@link #getSources()}. */
		String SOURCES = "sources";

		/** Configuration name for {@link #getImage()}. */
		String IMAGE = "image";

		@Override
		@ClassDefault(PageCommandSource.class)
		Class<? extends PageCommandSource> getImplementationClass();

		/**
		 * The title of the page.
		 *
		 * <p>
		 * Unset, the page takes the label of its only source; a page of several sources needs a
		 * title.
		 * </p>
		 */
		@Override
		ResKey getLabel();

		/**
		 * The icon of the row that opens the page, as a command of the menu has one.
		 */
		@Name(IMAGE)
		@Nullable
		ThemeImage getImage();

		/**
		 * The sources whose commands the page shows, in this order. A page does not contain
		 * another page.
		 */
		@Name(SOURCES)
		@DefaultContainer
		@EntryTag("command-source")
		@Options(fun = AllInAppImplementations.class)
		@TreeProperty
		List<PolymorphicConfiguration<? extends ViewCommandSource>> getSources();
	}

	private final ResKey _label;

	private final ThemeImage _image;

	private final List<ViewCommandSource> _sources = new ArrayList<>();

	/**
	 * Creates a new {@link PageCommandSource} from configuration.
	 */
	@CalledByReflection
	public PageCommandSource(InstantiationContext context, Config config) {
		for (PolymorphicConfiguration<? extends ViewCommandSource> sourceConfig : config.getSources()) {
			ViewCommandSource source = context.getInstance(sourceConfig);
			if (source instanceof PageCommandSource) {
				context.error("A page does not contain another page, at " + sourceConfig.location() + ".");
			} else if (source != null) {
				_sources.add(source);
			}
		}

		ResKey label = config.getLabel();
		if (label == null && _sources.size() == 1) {
			label = _sources.get(0).getLabel();
		}
		if (label == null) {
			context.error("A page needs a '" + Config.LABEL + "' unless it contains exactly one source, at "
				+ config.location() + ".");
		}
		_label = label;
		_image = config.getImage();
	}

	@Override
	public ResKey getLabel() {
		return _label;
	}

	/**
	 * The icon of the row that opens the page, or {@code null} for none.
	 */
	public ThemeImage getImage() {
		return _image;
	}

	/**
	 * The sources shown on the page.
	 */
	public List<ViewCommandSource> getSources() {
		return _sources;
	}

	@Override
	public List<CommandModel> getCommands(ViewContext context) {
		List<CommandModel> result = new ArrayList<>();
		for (ViewCommandSource source : _sources) {
			result.addAll(source.getCommands(context));
		}
		return result;
	}
}
