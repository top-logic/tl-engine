/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.document;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.search.expr.config.operations.binary.PdfFile;
import com.top_logic.util.error.TopLogicException;

/**
 * The {@link TLDocument} annotation of a type, resolved to its attributes: how a document object
 * of the type is read and how its source is written.
 *
 * <h2>Writing the source</h2>
 *
 * <p>
 * Every write of the source goes through {@link #prepare(DocumentKind, String)} and
 * {@link #store(TLObject, Write)}, together {@link #writeSource(TLObject, String)}. For a kind that
 * stores a file, such as <code>script</code>, the first runs the source with the rights of the
 * writer, the second stores source and file in the transaction of the caller. A source that makes no
 * file is refused there and stored nowhere. Showing and exporting a document never run its source.
 * </p>
 */
public final class DocumentType {

	private final TLStructuredTypePart _nameAttribute;

	private final TLStructuredTypePart _sourceAttribute;

	private final String _kind;

	private final TLStructuredTypePart _kindAttribute;

	private final TLStructuredTypePart _fileAttribute;

	private final TLStructuredType _type;

	/**
	 * What a write of the source stores.
	 *
	 * @param source
	 *        The new source.
	 * @param file
	 *        The file made of it, <code>null</code> for a kind whose files are exports.
	 */
	public record Write(String source, BinaryData file) {
		// Sole record.
	}

	private DocumentType(TLStructuredType type, TLStructuredTypePart nameAttribute,
			TLStructuredTypePart sourceAttribute, String kind, TLStructuredTypePart kindAttribute,
			TLStructuredTypePart fileAttribute) {
		_type = type;
		_nameAttribute = nameAttribute;
		_sourceAttribute = sourceAttribute;
		_kind = kind;
		_kindAttribute = kindAttribute;
		_fileAttribute = fileAttribute;
	}

	/**
	 * The document type of the given object, <code>null</code> when its type is not annotated as a
	 * document (or the value is no object).
	 */
	public static DocumentType of(Object value) {
		if (!(value instanceof TLObject object) || object.tType() == null) {
			return null;
		}
		return of(object.tType());
	}

	/**
	 * The document type of the given object.
	 *
	 * @throws TopLogicException
	 *         When the object is no document.
	 */
	public static DocumentType ofOrFail(TLObject document) {
		DocumentType type = of(document);
		if (type == null) {
			throw new TopLogicException(
				I18NConstants.ERROR_NO_DOCUMENT__OBJECT.fill(MetaLabelProvider.INSTANCE.getLabel(document)));
		}
		return type;
	}

	/**
	 * The document type of the given type, <code>null</code> when neither the type nor one of its
	 * generalizations is annotated as a document.
	 *
	 * @throws IllegalStateException
	 *         When the annotation names an attribute the type does not have, or not exactly one of
	 *         {@link TLDocument#getKind()} and {@link TLDocument#getKindAttribute()}.
	 */
	public static DocumentType of(TLStructuredType type) {
		TLDocument annotation = type.getAnnotation(TLDocument.class);
		if (annotation == null) {
			return null;
		}
		String kind = blankToNull(annotation.getKind());
		String kindAttribute = blankToNull(annotation.getKindAttribute());
		if ((kind == null) == (kindAttribute == null)) {
			throw new IllegalStateException("The document annotation of '" + type
				+ "' must name either a kind or a kind attribute.");
		}
		return new DocumentType(
			type,
			part(type, blankToNull(annotation.getNameAttribute())),
			part(type, annotation.getSource()),
			kind,
			part(type, kindAttribute),
			part(type, blankToNull(annotation.getFile())));
	}

	private static TLStructuredTypePart part(TLStructuredType type, String name) {
		if (name == null) {
			return null;
		}
		TLStructuredTypePart part = type.getPart(name);
		if (part == null) {
			throw new IllegalStateException(
				"The document annotation of '" + type + "' names the attribute '" + name + "', which it does not have.");
		}
		return part;
	}

	/**
	 * The attribute holding the source text.
	 */
	public TLStructuredTypePart getSourceAttribute() {
		return _sourceAttribute;
	}

	/**
	 * The attribute holding the kind, <code>null</code> when all documents of the type are of one
	 * kind.
	 */
	public TLStructuredTypePart getKindAttribute() {
		return _kindAttribute;
	}

	/**
	 * The attribute holding the file a document of a kind that stores one keeps, <code>null</code>
	 * when the type names none.
	 */
	public TLStructuredTypePart getFileAttribute() {
		return _fileAttribute;
	}

	/**
	 * The name of the given document: the value of its name attribute, else its label.
	 */
	public String name(TLObject document) {
		if (_nameAttribute != null) {
			Object name = document.tValue(_nameAttribute);
			if (name != null && !name.toString().isBlank()) {
				return name.toString();
			}
		}
		return MetaLabelProvider.INSTANCE.getLabel(document);
	}

	/**
	 * The source text of the given document, the empty text when there is none.
	 *
	 * <p>
	 * A string or long text is read as it is, an HTML text as its HTML with its images inlined.
	 * </p>
	 */
	public String source(TLObject document) {
		Object value = document.tValue(_sourceAttribute);
		if (value == null) {
			return "";
		}
		if (value instanceof CharSequence text) {
			return text.toString();
		}
		try {
			return PdfFile.renderWithLabelProvider(value);
		} catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	/**
	 * The name of the kind of the given document, <code>null</code> when its kind attribute is
	 * empty.
	 */
	public String kindName(TLObject document) {
		if (_kind != null) {
			return _kind;
		}
		Object value = document.tValue(_kindAttribute);
		if (value instanceof TLClassifier classifier) {
			return classifier.getName();
		}
		return value == null ? null : blankToNull(value.toString());
	}

	/**
	 * The kind of the given document.
	 *
	 * @throws TopLogicException
	 *         When the application has no kind of the name the document states.
	 */
	public DocumentKind kind(TLObject document) {
		return DocumentKinds.getInstance().getKindOrFail(String.valueOf(kindName(document)));
	}

	/**
	 * The file stored with the given document, <code>null</code> when there is none.
	 */
	public BinaryData file(TLObject document) {
		if (_fileAttribute == null) {
			return null;
		}
		return document.tValue(_fileAttribute) instanceof BinaryData file ? file : null;
	}

	/**
	 * What the kind of the given document reads of it.
	 */
	public DocumentContent content(TLObject document) {
		return new DocumentContent(name(document), source(document), file(document));
	}

	/**
	 * The formats the given document is exported to, the default first.
	 *
	 * @see DocumentKind#getFormats(DocumentContent)
	 */
	public List<DocumentFormat> formats(TLObject document) {
		return kind(document).getFormats(content(document));
	}

	/**
	 * Whether the source of the given document is the recipe of a file stored with it, so that a
	 * write of the source must go through {@link #writeSource(TLObject, String)}; <code>false</code>
	 * also for a kind the application does not have.
	 *
	 * @see DocumentKind#storesFile()
	 */
	public boolean storesFile(TLObject document) {
		DocumentKind kind = DocumentKinds.getInstance().getKind(String.valueOf(kindName(document)));
		return kind != null && kind.storesFile();
	}

	/**
	 * The given document as a complete HTML page.
	 *
	 * @see DocumentKind#view(DocumentContent)
	 */
	public String view(TLObject document) {
		return kind(document).view(content(document));
	}

	/**
	 * The format of the given name the given document is exported to, its default format for
	 * <code>null</code>.
	 *
	 * @throws TopLogicException
	 *         When the document offers no such format.
	 */
	public DocumentFormat format(TLObject document, String formatName) {
		DocumentKind kind = kind(document);
		List<DocumentFormat> formats = kind.getFormats(content(document));
		if (formats.isEmpty()) {
			throw new TopLogicException(I18NConstants.ERROR_NO_SUCH_FORMAT__KIND_FORMAT.fill(kind.getName(),
				String.valueOf(formatName)));
		}
		if (formatName == null || formatName.isBlank()) {
			return formats.get(0);
		}
		for (DocumentFormat format : formats) {
			if (format.name().equalsIgnoreCase(formatName.strip())) {
				return format;
			}
		}
		throw new TopLogicException(I18NConstants.ERROR_NO_SUCH_FORMAT__KIND_FORMAT.fill(kind.getName(), formatName));
	}

	/**
	 * The given document as a file of the given format.
	 *
	 * @see DocumentKind#export(DocumentContent, DocumentFormat)
	 */
	public BinaryData export(TLObject document, DocumentFormat format) {
		return kind(document).export(content(document), format);
	}

	/**
	 * Writes the source of the given document, in the transaction of the caller.
	 *
	 * @throws TopLogicException
	 *         When the kind of the document makes no file of the source; nothing is written then.
	 * @see #prepare(DocumentKind, String)
	 * @see #store(TLObject, Write)
	 */
	public void writeSource(TLObject document, String source) {
		store(document, prepare(kind(document), source));
	}

	/**
	 * What a write of the given source stores: for a kind that stores a file, the file made of the
	 * source, with the rights of the current user.
	 *
	 * <p>
	 * The first half of {@link #writeSource(TLObject, String)}, for a caller that stores the document
	 * in another thread, where the rights of the writer are not at hand: it prepares the write here and
	 * {@link #store(TLObject, Write) stores} it there.
	 * </p>
	 *
	 * @throws TopLogicException
	 *         When the kind makes no file of the source.
	 */
	public static Write prepare(DocumentKind kind, String source) {
		String text = source == null ? "" : source;
		return new Write(text, kind.generate(text));
	}

	/**
	 * Stores a {@link #prepare(DocumentKind, String) prepared} write in the given document, in the
	 * transaction of the caller: the source, and the file where the kind made one.
	 *
	 * @throws TopLogicException
	 *         When the write has a file and the type names no attribute for it.
	 */
	public void store(TLObject document, Write write) {
		if (write.file() != null && _fileAttribute == null) {
			throw new TopLogicException(
				I18NConstants.ERROR_NO_FILE_ATTRIBUTE__TYPE_KIND.fill(String.valueOf(_type), kindName(document)));
		}
		document.tUpdate(_sourceAttribute, write.source());
		if (_fileAttribute != null) {
			document.tUpdate(_fileAttribute, write.file());
		}
	}

	private static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value.strip();
	}

}
