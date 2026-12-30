/*
 * SPDX-FileCopyrightText: 2023 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.form.values.edit.editor;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

import jakarta.activation.MimeType;
import jakarta.activation.MimeTypeParseException;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.util.ResKey;
import com.top_logic.dsa.util.MimeTypes;
import com.top_logic.knowledge.gui.layout.upload.FileNameStrategy;
import com.top_logic.util.Resources;

/**
 * Filename strategy to check, if a filename has the allowed type.
 * 
 * <p>
 * An accepted type is a MIME type like <code>image/jpeg</code>, a MIME pattern like
 * <code>image/*</code>, a file pattern like <code>*.pdf</code>, a file extension in the spelling of
 * the HTML <code>accept</code> attribute like <code>.pdf</code>, or a complete file name. All of them
 * are compared without regard to case.
 * </p>
 * 
 * @author <a href="mailto:maziar.behdju@top-logic.com">Maziar Behdju</a>
 */
public class AcceptedTypesChecker implements FileNameStrategy {

	/** File pattern accepting every file. */
	private static final String ALL_FILES = "*.*";

	/** MIME type accepting every file. */
	private static final String ALL_TYPES = "*/*";

	/** Bare wildcard, the file pattern every file name ends with. */
	private static final String ANY_NAME = "*";

	/**
	 * Content types that do not tell the format of a file: the generic type, and the types clients
	 * declare for files of another format (a CSV file is an Excel file for a system with Excel
	 * installed).
	 */
	private static final Set<String> VAGUE_TYPES = Set.of(BinaryData.CONTENT_TYPE_OCTET_STREAM,
		"application/vnd.ms-excel", "application/x-zip-compressed");

	private Set<String> _acceptedMimeTypes = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);

	private List<String> _acceptedFilePattern = new ArrayList<>();

	private MimeTypes _mimeTypes = MimeTypes.getInstance();

	/**
	 * This constructor creates a new {@link AcceptedTypesChecker}.
	 * 
	 * @param acceptedTypes
	 *        Set of allowed MIME types and file endings.
	 */
	public AcceptedTypesChecker(Set<String> acceptedTypes) {
		if (!acceptsAll(acceptedTypes)) {
			for (String acceptedType : acceptedTypes) {
				if (acceptedType.contains("/")) {
					_acceptedMimeTypes.add(acceptedType);
				} else {
					_acceptedFilePattern.add(acceptedType);
				}
			}
		}
	}

	@Override
	public ResKey checkFileName(String fileName) {
		if (_acceptedMimeTypes.isEmpty() && _acceptedFilePattern.isEmpty()) {
			return null;
		}
		// Mime check
		if (acceptsMimeType(_mimeTypes.getMimeType(fileName))) {
			return null;
		}
		// Type check
		for (String acceptedType : _acceptedFilePattern) {
			String suffix = suffix(acceptedType);
			if (suffix != null) {
				if (fileName.length() >= suffix.length()
					&& fileName.substring(fileName.length() - suffix.length()).equalsIgnoreCase(suffix)) {
					return null;
				}
			} else {
				if (acceptedType.equalsIgnoreCase(fileName)) {
					return null;
				}
			}
		}

		return I18NConstants.ILLEGAL_FILE_TYPE__FILENAME__ALLOWED_TYPES.fill(fileName, getAcceptedTypesAsString(false));
	}

	/**
	 * Whether the given file is accepted by its name or by its declared content type.
	 * 
	 * <p>
	 * A file whose name is not {@link #checkFileName(String) accepted} is accepted, if its
	 * {@link BinaryData#getContentType() content type} is one of the accepted MIME types or matches
	 * an accepted MIME pattern. The generic type {@link BinaryData#CONTENT_TYPE_OCTET_STREAM} says
	 * nothing about the file, so that its name alone decides.
	 * </p>
	 * 
	 * @param file
	 *        The file to check. Its content is not inspected.
	 */
	public boolean acceptsFile(BinaryData file) {
		if (checkFileName(file.getName()) == null) {
			return true;
		}
		String declaredType = baseType(file.getContentType());
		return declaredType != null && !BinaryData.CONTENT_TYPE_OCTET_STREAM.equalsIgnoreCase(declaredType)
			&& acceptsMimeType(declaredType);
	}

	/**
	 * Whether a file of the given content type can be an accepted one, as long as nothing but its
	 * content type is known.
	 *
	 * <p>
	 * The answer is <code>false</code> only for a content type that tells the format of the file and
	 * differs from every accepted type, including the types of the accepted file extensions. An
	 * accepted extension without a known content type may be that of any file.
	 * </p>
	 *
	 * @param contentType
	 *        The content type a client declares for the file, empty or <code>null</code> if it is
	 *        unknown.
	 */
	public boolean mayAcceptContentType(String contentType) {
		if (_acceptedMimeTypes.isEmpty() && _acceptedFilePattern.isEmpty()) {
			return true;
		}
		String declaredType = baseType(contentType);
		if (declaredType == null || VAGUE_TYPES.contains(declaredType.toLowerCase(Locale.ROOT))
			|| acceptsMimeType(declaredType)) {
			return true;
		}
		for (String filePattern : _acceptedFilePattern) {
			String suffix = suffix(filePattern);
			String patternType = _mimeTypes.getMimeType(suffix == null ? filePattern : "x" + suffix);
			if (BinaryData.CONTENT_TYPE_OCTET_STREAM.equals(patternType) || mayBeSameFormat(patternType, declaredType)) {
				return true;
			}
		}
		return _acceptedMimeTypes.stream().anyMatch(type -> mayBeSameFormat(type, declaredType));
	}

	/**
	 * Whether the given content types can be names of the same format.
	 *
	 * <p>
	 * Many formats have several names, which differ in the main type (<code>text/rtf</code> and
	 * <code>application/rtf</code>) or in the prefix <code>x-</code> (<code>audio/x-wav</code> and
	 * <code>audio/wav</code>). The names of audio and video formats vary so much that only the main
	 * type is compared.
	 * </p>
	 */
	private static boolean mayBeSameFormat(String type1, String type2) {
		String main1 = mainType(type1);
		if (main1.equals(mainType(type2)) && (main1.equals("audio") || main1.equals("video"))) {
			return true;
		}
		return formatName(type1).equals(formatName(type2));
	}

	private static String mainType(String mimeType) {
		return mimeType.substring(0, mimeType.indexOf('/')).toLowerCase(Locale.ROOT);
	}

	/** The part of the given MIME type after the main type, without the prefix <code>x-</code>. */
	private static String formatName(String mimeType) {
		String subType = mimeType.substring(mimeType.indexOf('/') + 1).toLowerCase(Locale.ROOT);
		return subType.startsWith("x-") ? subType.substring(2) : subType;
	}

	private boolean acceptsMimeType(String mimeType) {
		return _acceptedMimeTypes.contains(mimeType)
			|| _acceptedMimeTypes.contains(mimeType.split("/")[0] + "/*");
	}

	/**
	 * The given content type without its parameters, <code>null</code> if there is none or it is
	 * malformed.
	 */
	private static String baseType(String contentType) {
		if (contentType == null) {
			return null;
		}
		try {
			return new MimeType(contentType).getBaseType();
		} catch (MimeTypeParseException ex) {
			return null;
		}
	}

	/**
	 * The end a file name must have to match the given file pattern, <code>null</code> if the pattern
	 * is a complete file name.
	 */
	private static String suffix(String filePattern) {
		int wildcardIndex = filePattern.lastIndexOf('*');
		if (wildcardIndex >= 0) {
			return filePattern.substring(wildcardIndex + 1);
		}
		return filePattern.startsWith(".") ? filePattern : null;
	}

	/**
	 * Return a comma separated string of the accepted types.
	 * 
	 * @param resolveMimeTypes
	 *        true for getting MIME types for accepted file names
	 */
	public String getAcceptedTypesAsString(boolean resolveMimeTypes) {
		StringBuilder toReturn = new StringBuilder();
		for (Iterator<String> it = _acceptedMimeTypes.iterator(); it.hasNext();) {
			if (toReturn.length() > 0) {
				toReturn.append(",");
			}
			toReturn.append(it.next());
		}
		
		for (Iterator<String> it = _acceptedFilePattern.iterator(); it.hasNext();) {
			if (toReturn.length() > 0) {
				toReturn.append(",");
			}

			String filePattern = it.next();
			if (resolveMimeTypes) {
				toReturn.append(filePattern.replace("*", ""));
			} else {
				toReturn.append(filePattern);
			}
		}
		return toReturn.toString();
	}

	/**
	 * The names of the given accepted types in the language of the current user, for telling the
	 * user which files are accepted.
	 * 
	 * <p>
	 * A MIME type or MIME pattern is named by its translation in
	 * {@link com.top_logic.util.I18NConstants#MIMETYPE_NAMES}, or by itself if there is none. A file
	 * pattern such as <code>*.zip</code> or <code>.zip</code> is named like the MIME type of its file
	 * extension, or by the extension in upper case if that type has no name.
	 * </p>
	 * 
	 * @param acceptedTypes
	 *        Allowed MIME types, MIME patterns and file patterns, see
	 *        {@link #AcceptedTypesChecker(Set)}.
	 * @return The names in the order of the given types, each name once. Empty, if every file is
	 *         accepted.
	 */
	public static List<String> typeNames(Collection<String> acceptedTypes) {
		if (acceptsAll(acceptedTypes)) {
			return List.of();
		}
		Set<String> result = new LinkedHashSet<>();
		for (String acceptedType : acceptedTypes) {
			result.add(acceptedType.contains("/") ? mimeTypeName(acceptedType) : filePatternName(acceptedType));
		}
		return new ArrayList<>(result);
	}

	/**
	 * Whether one of the given accepted types is a wildcard accepting every file: <code>*.*</code>,
	 * <code>*&#47;*</code>, or a bare <code>*</code>.
	 * 
	 * @param acceptedTypes
	 *        Allowed MIME types, MIME patterns and file patterns, see
	 *        {@link #AcceptedTypesChecker(Set)}.
	 */
	public static boolean acceptsAll(Collection<String> acceptedTypes) {
		return acceptedTypes.contains(ALL_FILES) || acceptedTypes.contains(ALL_TYPES)
			|| acceptedTypes.contains(ANY_NAME);
	}

	private static String mimeTypeName(String mimeType) {
		String name = translatedName(mimeType);
		return name == null ? mimeType : name;
	}

	private static String filePatternName(String filePattern) {
		String suffix = suffix(filePattern);
		if (suffix == null || suffix.length() < 2 || suffix.charAt(0) != '.') {
			// Not a pattern for a file extension.
			return filePattern;
		}
		String mimeType = MimeTypes.getInstance().getMimeType("x" + suffix);
		// The type of an unknown extension says nothing about the file.
		String name = BinaryData.CONTENT_TYPE_OCTET_STREAM.equals(mimeType) ? null : translatedName(mimeType);
		return name == null ? suffix.substring(1).toUpperCase(Locale.ROOT) : name;
	}

	/** The translated name of the given MIME type, <code>null</code> if there is none. */
	private static String translatedName(String mimeType) {
		return Resources.getInstance()
			.getString(com.top_logic.util.I18NConstants.MIMETYPE_NAMES.key(mimeType), null);
	}
}
