/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.document;

import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.layout.form.values.edit.annotation.OptionLabels;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.provider.PartNamesOptionProvider;
import com.top_logic.layout.table.provider.ColumnOptionLabelProvider;
import com.top_logic.layout.table.provider.ColumnOptionMapping;
import com.top_logic.model.annotate.AnnotationInheritance;
import com.top_logic.model.annotate.AnnotationInheritance.Policy;
import com.top_logic.model.annotate.TLTypeKind;
import com.top_logic.model.annotate.TargetType;
import com.top_logic.model.config.TLTypeAnnotation;

/**
 * Marks the instances of the annotated type as documents: a source in an attribute, shown by the
 * {@link DocumentKind kind} of the document. A text document is exported to files on demand; a
 * document of kind <code>script</code> stores the file its script makes in a further attribute.
 *
 * <p>
 * Example: <code>&lt;document name="name" source="text" kind="markdown"/&gt;</code>. A type that
 * holds documents of several kinds names the attribute holding the kind instead:
 * <code>&lt;document source="text" kind-attribute="format" file="file"/&gt;</code>.
 * </p>
 *
 * <p>
 * Specializations of the annotated type inherit the annotation.
 * </p>
 *
 * @see DocumentType
 */
@TagName(TLDocument.TAG_NAME)
@TargetType(value = { TLTypeKind.REF, TLTypeKind.COMPOSITION })
@AnnotationInheritance(Policy.INHERIT)
@InApp
@Label("Document")
public interface TLDocument extends TLTypeAnnotation {

	/** Name of the tag defining a {@link TLDocument} annotation. */
	String TAG_NAME = "document";

	/** @see #getNameAttribute() */
	String NAME = "name";

	/** @see #getSource() */
	String SOURCE = "source";

	/** @see #getKind() */
	String KIND = "kind";

	/** @see #getKindAttribute() */
	String KIND_ATTRIBUTE = "kind-attribute";

	/** @see #getFile() */
	String FILE = "file";

	/**
	 * The attribute holding the name of a document: its title, and the name of an exported file
	 * without the extension.
	 *
	 * <p>
	 * Without it, the label of the object is the name.
	 * </p>
	 */
	@Name(NAME)
	@Nullable
	@Options(fun = PartNamesOptionProvider.class, mapping = ColumnOptionMapping.class)
	@OptionLabels(value = ColumnOptionLabelProvider.class)
	String getNameAttribute();

	/**
	 * The attribute holding the source text of a document: a string, a long text or an HTML text.
	 */
	@Name(SOURCE)
	@Mandatory
	@Options(fun = PartNamesOptionProvider.class, mapping = ColumnOptionMapping.class)
	@OptionLabels(value = ColumnOptionLabelProvider.class)
	String getSource();

	/**
	 * The name of the kind of all documents of the type, e.g. <code>markdown</code>,
	 * <code>html</code> or <code>script</code>.
	 *
	 * <p>
	 * Exactly one of this and {@link #getKindAttribute()} is given.
	 * </p>
	 *
	 * @see DocumentKinds
	 */
	@Name(KIND)
	@Nullable
	String getKind();

	/**
	 * The attribute holding the name of the kind of a document, for a type whose documents are of
	 * several kinds: a string, or an enumeration whose classifiers are named after the kinds.
	 *
	 * <p>
	 * Exactly one of this and {@link #getKind()} is given.
	 * </p>
	 */
	@Name(KIND_ATTRIBUTE)
	@Nullable
	@Options(fun = PartNamesOptionProvider.class, mapping = ColumnOptionMapping.class)
	@OptionLabels(value = ColumnOptionLabelProvider.class)
	String getKindAttribute();

	/**
	 * The binary attribute holding the file a document of kind <code>script</code> stores: the
	 * result of its script, made when the source is written.
	 *
	 * <p>
	 * Needed for documents of a kind that stores a file; a type whose documents are text only does
	 * without.
	 * </p>
	 *
	 * @see DocumentKind#generate(String)
	 */
	@Name(FILE)
	@Nullable
	@Options(fun = PartNamesOptionProvider.class, mapping = ColumnOptionMapping.class)
	@OptionLabels(value = ColumnOptionLabelProvider.class)
	String getFile();

}
