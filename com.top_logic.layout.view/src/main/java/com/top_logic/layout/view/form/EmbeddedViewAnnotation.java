/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.layout.view.ViewRef;
import com.top_logic.layout.view.ViewRefFormat;

/**
 * Model annotation naming a view file that a form embeds for an object.
 *
 * <p>
 * The embedded view edits the object through the surrounding form: its
 * <code>&lt;field&gt;</code> and <code>&lt;composition-table attribute="..."&gt;</code> elements
 * bind to the form without any declaration. Elements reading channels reach the object through the
 * {@link #getSelfChannel() self channel}.
 * </p>
 *
 * @see TLAttributeView
 * @see TLFormView
 */
public interface EmbeddedViewAnnotation extends ConfigurationItem {

	/** Configuration name for {@link #getView()}. */
	String VIEW = "view";

	/** Configuration name for {@link #getSelfChannel()}. */
	String SELF_CHANNEL = "self-channel";

	/**
	 * Path of the view file, relative to <code>/WEB-INF/views/</code>, as in
	 * <code>&lt;view-ref view="..."/&gt;</code>.
	 */
	@Name(VIEW)
	@Mandatory
	@Format(ViewRefFormat.class)
	ViewRef getView();

	/** @see #getView() */
	void setView(ViewRef value);

	/**
	 * The name of a channel of the {@link #getView() view} holding the object of the form the view
	 * is embedded in.
	 *
	 * <p>
	 * The channel holds the stored object, not the values entered while the form is edited: its
	 * value changes when the form shows another object, not while the user types. For an object
	 * that is not stored yet (the draft of a create dialog, a new row of a table), it holds that
	 * new object. The view reads the channel, it cannot write it.
	 * </p>
	 *
	 * <p>
	 * The view must declare the channel among its <code>&lt;channels&gt;</code>; a view that does
	 * not is shown as the placeholder of a view that cannot be loaded. Without a self channel, no
	 * channel of the view is bound.
	 * </p>
	 */
	@Name(SELF_CHANNEL)
	@Nullable
	String getSelfChannel();

	/** @see #getSelfChannel() */
	void setSelfChannel(String value);

}
