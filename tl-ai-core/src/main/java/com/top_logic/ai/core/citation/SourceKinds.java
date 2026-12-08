/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.citation;

import com.top_logic.ai.tool.api.ReadSource;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLType;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.Resources;
import com.top_logic.util.model.ModelService;

/**
 * The {@link ReadSource#kind() kind} of a source a run read: what the source is.
 *
 * <p>
 * The tool that read a source decides its kind, never the model and never the configuration: a web
 * page is {@link #WEB}, an object of the application has the qualified name of its model type. Every
 * source a run read can be cited, whatever its kind; the kind only says what a reader is told the
 * source is.
 * </p>
 */
public final class SourceKinds {

	/** A web page {@code webFetch} or the browser read. */
	public static final String WEB = "web";

	/** An object of the application whose model type is not known. */
	public static final String OBJECT = "object";

	private SourceKinds() {
		// Static methods only.
	}

	/**
	 * The kind of an object of the application a read tool showed.
	 *
	 * @return The qualified name of the object's type, {@link #OBJECT} for an object without one.
	 */
	public static String of(TLObject object) {
		TLStructuredType type = object == null ? null : object.tType();
		return type == null ? OBJECT : TLModelUtil.qualifiedName(type);
	}

	/** Whether a source of this kind is a web page. A source without a kind is one. */
	public static boolean isWeb(String kind) {
		return kind == null || kind.isBlank() || WEB.equals(kind.trim());
	}

	/**
	 * What to call a source of this kind in front of a reader, in the current account's language.
	 *
	 * @return The label of the model type the kind names, a general word for a web page and for
	 *         every other kind. Empty outside an application.
	 */
	public static String label(String kind) {
		if (!ResourcesModule.Module.INSTANCE.isActive()) {
			return "";
		}
		if (isWeb(kind)) {
			return text(I18NConstants.SOURCE_KIND_WEB);
		}
		TLType type = typeNamed(kind.trim());
		return type == null ? text(I18NConstants.SOURCE_KIND_OBJECT) : MetaLabelProvider.INSTANCE.getLabel(type);
	}

	private static TLType typeNamed(String qualifiedName) {
		int separator = qualifiedName.indexOf(TLModelUtil.QUALIFIED_NAME_SEPARATOR);
		if (separator <= 0 || !ModelService.Module.INSTANCE.isActive()) {
			return null;
		}
		TLModule module = ModelService.getApplicationModel().getModule(qualifiedName.substring(0, separator));
		return module == null ? null : module.getType(qualifiedName.substring(separator + 1));
	}

	private static String text(ResKey key) {
		return Resources.getInstance().getString(key);
	}
}
