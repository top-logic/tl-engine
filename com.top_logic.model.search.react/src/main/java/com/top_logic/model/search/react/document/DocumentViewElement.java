/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.react.document;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.TypeIcon;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.ChannelRefFormat;
import com.top_logic.model.search.document.TLDocument;

/**
 * Shows the object of a channel as a document: an object of a type annotated with
 * {@link TLDocument}.
 *
 * <p>
 * A panel whose title is the name of the document (unless switched off) and whose toolbar offers an
 * edit switch while the user may write the source attribute (not for a document whose source makes
 * a file), a download command for a sole format or a download menu with one entry per format, and to maximize the panel. Its
 * body is the rendering of the document - a Markdown or HTML text as a page in a sandboxed frame,
 * the stored file of a script document by its format - and, in edit mode, the field of the source
 * attribute with save and cancel. The view follows changes of the object made
 * elsewhere. While the channel holds no such object, the element shows nothing.
 * </p>
 *
 * @see DocumentViewControl
 */
@InApp
public class DocumentViewElement implements UIElement {

	/**
	 * Configuration of {@link DocumentViewElement}.
	 */
	@TagName("document-view")
	@TypeIcon("css:bi bi-file-earmark-richtext")
	public interface Config extends UIElement.Config {

		/** Configuration name for {@link #getInput()}. */
		String INPUT = "input";

		/** Configuration name for {@link #getShowName()}. */
		String SHOW_NAME = "show-name";

		@Override
		@ClassDefault(DocumentViewElement.class)
		Class<? extends UIElement> getImplementationClass();

		/**
		 * The channel holding the document to show.
		 */
		@Name(INPUT)
		@Mandatory
		@Format(ChannelRefFormat.class)
		ChannelRef getInput();

		/**
		 * Whether the title bar of the view shows the name of the document.
		 *
		 * <p>
		 * Switched off where the surrounding names the document already, e.g. the header of a pane
		 * presenting it.
		 * </p>
		 */
		@Name(SHOW_NAME)
		@BooleanDefault(true)
		boolean getShowName();
	}

	private final ChannelRef _input;

	private final boolean _showName;

	/**
	 * Creates a {@link DocumentViewElement} from configuration.
	 */
	@CalledByReflection
	public DocumentViewElement(InstantiationContext context, Config config) {
		_input = config.getInput();
		_showName = config.getShowName();
	}

	@Override
	public IReactControl createControl(ViewContext context) {
		return new DocumentViewControl(context, context.resolveChannel(_input), _showName);
	}

}
