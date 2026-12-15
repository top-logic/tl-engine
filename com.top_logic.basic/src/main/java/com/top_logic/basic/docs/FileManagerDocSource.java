/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.docs;

import java.io.File;
import java.util.Map;
import java.util.TreeMap;

import com.top_logic.basic.FileManager;
import com.top_logic.basic.io.binary.BinaryData;

/**
 * {@link DocSource} reading a folder of the web application through a {@link FileManager}.
 *
 * <p>
 * The {@link FileManager} resolves the overlays of the web application, so a file of an application
 * replaces the file of the same path of a module it uses, like any other web application resource.
 * The {@link DocFile#location() location} of a file is its web application resource name, e.g.
 * {@code /WEB-INF/help/en/views/tables.md}.
 * </p>
 */
public final class FileManagerDocSource implements DocSource {

	private static final String SEPARATOR = "/";

	private final FileManager _fileManager;

	private final String _root;

	/**
	 * Creates a {@link FileManagerDocSource} reading through the {@link FileManager} of the
	 * application.
	 *
	 * @see #FileManagerDocSource(FileManager, String)
	 */
	public FileManagerDocSource(String root) {
		this(FileManager.getInstance(), root);
	}

	/**
	 * Creates a {@link FileManagerDocSource}.
	 *
	 * @param fileManager
	 *        The {@link FileManager} to read the files with.
	 * @param root
	 *        The web application folder holding the files, e.g. {@code /WEB-INF/help/en/}. A missing
	 *        leading or trailing {@code /} is added.
	 */
	public FileManagerDocSource(FileManager fileManager, String root) {
		_fileManager = fileManager;
		String normalized = root.startsWith(SEPARATOR) ? root : SEPARATOR + root;
		_root = normalized.endsWith(SEPARATOR) ? normalized : normalized + SEPARATOR;
	}

	/**
	 * The web application folder holding the files, with leading and trailing {@code /}.
	 */
	public String getRoot() {
		return _root;
	}

	@Override
	public Map<String, DocFile> files() {
		Map<String, DocFile> result = new TreeMap<>();
		collect(_root, result);
		return result;
	}

	private void collect(String folder, Map<String, DocFile> result) {
		for (String resource : _fileManager.getResourcePaths(folder)) {
			if (_fileManager.isDirectory(resource)) {
				collect(resource, result);
			} else {
				String path = resource.substring(_root.length());
				result.put(path, new DocFile(path, null, resource));
			}
		}
	}

	@Override
	public BinaryData getData(String path) {
		return _fileManager.getDataOrNull(_root + path);
	}

	@Override
	public long fingerprint() {
		long result = 1;
		for (String path : files().keySet()) {
			String resource = _root + path;
			result = 31 * result + resource.hashCode();
			File file = _fileManager.getIDEFileOrNull(resource);
			if (file != null) {
				result = 31 * result + file.hashCode();
				result = 31 * result + file.lastModified();
				result = 31 * result + file.length();
			} else {
				BinaryData data = _fileManager.getDataOrNull(resource);
				result = 31 * result + (data == null ? -1 : data.getSize());
			}
		}
		return result;
	}

	@Override
	public boolean equals(Object obj) {
		return obj instanceof FileManagerDocSource other && other._fileManager == _fileManager
			&& other._root.equals(_root);
	}

	@Override
	public int hashCode() {
		return System.identityHashCode(_fileManager) * 31 + _root.hashCode();
	}

	@Override
	public String toString() {
		return "webapp:" + _root;
	}

}
