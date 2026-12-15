/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.wysiwyg;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.TreeProperty;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.form.values.edit.AllInAppImplementations;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.html.HtmlText;
import com.top_logic.layout.react.field.FieldSpec;
import com.top_logic.layout.react.field.ReactFieldControlProvider;
import com.top_logic.layout.view.command.ViewCommand;
import com.top_logic.layout.wysiwyg.ui.StructuredText;
import com.top_logic.layout.wysiwyg.ui.TLObjectLinkUtil;
import com.top_logic.model.annotate.TLTypeKind;
import com.top_logic.model.annotate.TargetType;

/**
 * {@link ReactFieldControlProvider} for {@code tl.model.wysiwyg:Html} attributes.
 *
 * <p>
 * The editor's toolbar carries the commands the configuration gives it, next to the formatting
 * buttons of the editor itself. Such a command does whatever a command of the surrounding view
 * does - open a dialog, run a script, write a channel - and reaches the text through the
 * insertion channel: what it writes there is inserted at the cursor.
 * </p>
 *
 * <p>
 * With {@link Config#getMentions() mentions}, typing a trigger character such as <code>@</code>
 * offers a list of objects matching the text typed after it, and picking one inserts a link to it.
 * </p>
 *
 * @implNote The editor is {@link #isLarge(FieldSpec) large}: where it has no room, the
 *           {@link #htmlPreview(StructuredText) first line} of the formatted text stands for it.
 */
@Label("Formatted text editor")
@InApp
@TargetType(value = TLTypeKind.STRING, name = WysiwygControlProvider.HTML_TYPE)
public class WysiwygControlProvider implements ReactFieldControlProvider {

	/** Qualified name of the model type of the formatted texts edited here. */
	public static final String HTML_TYPE = "tl.model.wysiwyg:Html";

	/**
	 * Configuration options for {@link WysiwygControlProvider}.
	 */
	public interface Config extends PolymorphicConfiguration<WysiwygControlProvider> {

		/** @see #getCommands() */
		String COMMANDS = "commands";

		/** @see #getInsertChannel() */
		String INSERT_CHANNEL = "insert-channel";

		/** @see #getMentions() */
		String MENTIONS = "mentions";

		@Override
		@ClassDefault(WysiwygControlProvider.class)
		Class<? extends WysiwygControlProvider> getImplementationClass();

		/**
		 * Commands the editor's toolbar offers beyond its formatting buttons.
		 *
		 * <p>
		 * A command goes to the toolbar unless it says otherwise, as every command placed in a
		 * toolbar does. The commands see the channels of the view the edited field is displayed
		 * in, so they take their input from it and hand it on to the dialogs they open, and they
		 * reach the text through the insertion channel.
		 * </p>
		 */
		@Name(COMMANDS)
		@EntryTag("command")
		@Options(fun = AllInAppImplementations.class)
		@TreeProperty
		List<ViewCommand.Config> getCommands();

		/**
		 * Name of the channel whose text the editor inserts at the cursor.
		 *
		 * <p>
		 * Declared where the editor's commands need somewhere to write their result to; the
		 * channel then exists for them alone, beside the channels of the surrounding view. A view
		 * names the channels it works with, and this is one of them.
		 * </p>
		 *
		 * <p>
		 * Left unset, the editor has no such channel and its commands act on the view only.
		 * </p>
		 */
		@Name(INSERT_CHANNEL)
		@Nullable
		String getInsertChannel();

		/**
		 * The ways of referring to objects by typing a trigger character.
		 *
		 * <p>
		 * Typing the trigger character of a mention offers the objects its function computes for
		 * the text typed after it; picking one inserts a link to the object. Each mention has a
		 * trigger character of its own.
		 * </p>
		 */
		@Name(MENTIONS)
		@EntryTag("mention")
		List<Mention.Config> getMentions();

	}

	private final List<ViewCommand> _commands = new ArrayList<>();

	private final List<ViewCommand.Config> _commandConfigs = new ArrayList<>();

	private final String _insertChannel;

	private final List<Mention> _mentions = new ArrayList<>();

	/**
	 * Creates a {@link WysiwygControlProvider} from configuration.
	 */
	@CalledByReflection
	public WysiwygControlProvider(InstantiationContext context, Config config) {
		for (ViewCommand.Config commandConfig : config.getCommands()) {
			ViewCommand command = context.getInstance(commandConfig);
			if (command != null) {
				_commands.add(command);
				_commandConfigs.add(commandConfig);
			}
		}
		_insertChannel = config.getInsertChannel();

		Set<String> triggers = new HashSet<>();
		for (Mention.Config mentionConfig : config.getMentions()) {
			String trigger = mentionConfig.getTrigger();
			if (trigger == null || trigger.codePointCount(0, trigger.length()) != 1) {
				context.error("The trigger of a mention must be a single character, not '" + trigger + "'.");
				continue;
			}
			if (!triggers.add(trigger)) {
				context.error("The trigger '" + trigger + "' is used by more than one mention of the editor.");
				continue;
			}
			_mentions.add(new Mention(context, mentionConfig));
		}
	}

	@Override
	public ReactControl createControl(ReactContext context, FieldSpec field, FieldModel model) {
		ReactWysiwygControl control =
			new ReactWysiwygControl(context, model, _commands, _commandConfigs, _insertChannel);
		control.setMentions(_mentions);
		return control;
	}

	@Override
	public boolean isLarge(FieldSpec field) {
		return true;
	}

	@Override
	public String previewText(FieldSpec field, Object value) {
		if (value instanceof StructuredText text) {
			return htmlPreview(text);
		}
		return ReactFieldControlProvider.super.previewText(field, value);
	}

	@Override
	public boolean isEmpty(FieldSpec field, Object value) {
		if (value instanceof StructuredText text) {
			return isEmptyHtml(text);
		}
		return ReactFieldControlProvider.super.isEmpty(field, value);
	}

	/**
	 * Whether the given formatted text displays nothing: it has no embedded images, and its source
	 * {@link HtmlText#isEmpty(String) displays nothing}.
	 *
	 * @param text
	 *        The formatted text, or {@code null}.
	 */
	public static boolean isEmptyHtml(StructuredText text) {
		if (text == null) {
			return true;
		}
		if (!StructuredText.getImagesNullSafe(text).isEmpty()) {
			return false;
		}
		return HtmlText.isEmpty(text.getSourceCode());
	}

	/**
	 * The first line of the given formatted text, see {@link HtmlText#firstLine(Element)}.
	 *
	 * <p>
	 * A link to an object that the current user may not discover shows the placeholder of a masked
	 * element, see {@link TLObjectLinkUtil#maskLinks(String, java.util.function.Function)}.
	 * </p>
	 *
	 * @param text
	 *        The formatted text, or {@code null}.
	 * @return The text of the first line, the empty string where there is none.
	 */
	public static String htmlPreview(StructuredText text) {
		if (text == null) {
			return "";
		}
		String source = text.getSourceCode();
		if (source == null || source.isBlank()) {
			return "";
		}
		Document document = TLObjectLinkUtil.parseTrackedFragment(source);
		TLObjectLinkUtil.maskLinks(document, source, null);
		return HtmlText.firstLine(document.body());
	}

}
