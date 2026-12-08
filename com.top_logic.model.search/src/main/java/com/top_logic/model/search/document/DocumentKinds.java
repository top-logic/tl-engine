/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.document;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.category.ScriptingCategory;
import com.top_logic.util.error.TopLogicException;

/**
 * The {@link DocumentKind}s of the application, by name.
 *
 * <p>
 * A module contributes the kinds it can show and export with an entry in its configuration, keyed
 * by the name of the kind. This module contributes <code>markdown</code>, <code>html</code> and
 * <code>script</code>. The {@link FileView}s of the files a script makes are contributed the same
 * way, keyed by format: a view that needs a library this module does not depend on - the slide
 * pictures of <code>tl-presentation</code> - comes from the module that has it.
 * </p>
 */
@Label("Document kinds")
@ServiceCategory.Of(ScriptingCategory.class)
public class DocumentKinds extends ConfiguredManagedClass<DocumentKinds.Config<?>> {

	/**
	 * Configuration of {@link DocumentKinds}.
	 */
	public interface Config<I extends DocumentKinds> extends ConfiguredManagedClass.Config<I> {

		/** @see #getKinds() */
		String KINDS = "kinds";

		/**
		 * The kinds, by name.
		 */
		@Name(KINDS)
		@Key(DocumentKind.Config.NAME)
		@EntryTag("kind")
		List<DocumentKind.Config<?>> getKinds();

		/** @see #getFileViews() */
		String FILE_VIEWS = "file-views";

		/**
		 * The views of the files a document stores, by format.
		 */
		@Name(FILE_VIEWS)
		@Key(FileView.Config.FORMAT)
		@EntryTag("file-view")
		List<FileView.Config<?>> getFileViews();
	}

	private final Map<String, DocumentKind> _kinds = new LinkedHashMap<>();

	private final Map<String, FileView> _fileViews = new LinkedHashMap<>();

	/**
	 * Creates a {@link DocumentKinds} from configuration.
	 */
	public DocumentKinds(InstantiationContext context, Config<?> config) {
		super(context, config);
		for (DocumentKind.Config<?> kind : config.getKinds()) {
			_kinds.put(kind.getName(), context.getInstance(kind));
		}
		for (FileView.Config<?> view : config.getFileViews()) {
			_fileViews.put(view.getFormat(), context.getInstance(view));
		}
	}

	/**
	 * The names of the kinds, in the order of their configuration.
	 */
	public Set<String> getNames() {
		return Collections.unmodifiableSet(_kinds.keySet());
	}

	/**
	 * The kind of the given name, <code>null</code> when there is none.
	 */
	public DocumentKind getKind(String name) {
		return _kinds.get(name);
	}

	/**
	 * The kind of the given name.
	 *
	 * @throws TopLogicException
	 *         When there is no such kind.
	 */
	public DocumentKind getKindOrFail(String name) {
		DocumentKind kind = getKind(name);
		if (kind == null) {
			throw new TopLogicException(
				I18NConstants.ERROR_NO_SUCH_KIND__KIND_KNOWN.fill(name, String.join(", ", getNames())));
		}
		return kind;
	}

	/**
	 * The view of files of the given format, <code>null</code> when there is none.
	 */
	public FileView getFileView(String format) {
		return _fileViews.get(format);
	}

	/**
	 * The service instance.
	 */
	public static DocumentKinds getInstance() {
		return Module.INSTANCE.getImplementationInstance();
	}

	/**
	 * Module of {@link DocumentKinds}.
	 */
	public static final class Module extends TypedRuntimeModule<DocumentKinds> {

		/** The module instance. */
		public static final Module INSTANCE = new Module();

		private Module() {
			// Singleton.
		}

		@Override
		public Class<DocumentKinds> getImplementation() {
			return DocumentKinds.class;
		}
	}

}
