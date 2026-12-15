/*
 * SPDX-FileCopyrightText: 2023 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.form.values.edit.editor;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.util.ResKey;
import com.top_logic.dsa.util.MimeTypes;
import com.top_logic.knowledge.gui.layout.upload.FileNameStrategy;
import com.top_logic.util.Resources;

/**
 * Filename strategy to check, if a filename has the allowed type.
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

	private Set<String> _acceptedMimeTypes = new HashSet<>();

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
		String fileMimeType = _mimeTypes.getMimeType(fileName);
		String fileMainMimeType = fileMimeType.split("/")[0] + "/*";
		if (_acceptedMimeTypes.contains(fileMimeType) || _acceptedMimeTypes.contains(fileMainMimeType)) {
			return null;
		}
		// Type check
		for (String acceptedType : _acceptedFilePattern) {
			int wildcardIndex = acceptedType.lastIndexOf('*');
			if (wildcardIndex >= 0) {
				String pattern = acceptedType.substring(wildcardIndex + 1);
				if (fileName.length() >= pattern.length()
					&& fileName.substring(fileName.length() - pattern.length()).equalsIgnoreCase(pattern)) {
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
	 * pattern such as <code>*.zip</code> is named like the MIME type of its file extension, or by the
	 * extension in upper case if that type has no name.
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
		String suffix = filePattern.substring(filePattern.lastIndexOf('*') + 1);
		if (suffix.length() < 2 || suffix.length() == filePattern.length() || suffix.charAt(0) != '.') {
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
