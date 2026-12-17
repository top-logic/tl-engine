/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.Environment;
import com.top_logic.basic.FileManager;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;

/**
 * Decides which web application resources may be read and written by configurable parts of the
 * application such as scripts and views.
 * 
 * <p>
 * Access is limited to the folders listed in the {@link Config}. A resource outside of these folders
 * is neither readable nor writable.
 * </p>
 * 
 * <p>
 * The {@link FileManager} does not enforce these limits. Code accessing a resource on behalf of a
 * script or a view first converts the requested path with {@link #normalize(String)}, checks the
 * result, and passes exactly this result to the {@link FileManager}.
 * </p>
 */
public class ResourceAccess {

	/**
	 * Application configuration of the accessible resource folders.
	 */
	public interface Config extends ConfigurationItem {

		/**
		 * @see #getReadable()
		 */
		String READABLE = "readable";

		/**
		 * @see #getWritable()
		 */
		String WRITABLE = "writable";

		/**
		 * Folders whose contents can be read, including all sub-folders.
		 */
		@Name(READABLE)
		@Key(Folder.PATH)
		@EntryTag(Folder.TAG)
		List<Folder> getReadable();

		/**
		 * Folders whose contents can be written, including all sub-folders.
		 * 
		 * <p>
		 * Being writable does not make a folder readable.
		 * </p>
		 */
		@Name(WRITABLE)
		@Key(Folder.PATH)
		@EntryTag(Folder.TAG)
		List<Folder> getWritable();

		/**
		 * A folder of the web application.
		 */
		interface Folder extends ConfigurationItem {

			/**
			 * Name of the element describing a {@link Folder}.
			 */
			String TAG = "folder";

			/**
			 * @see #getPath()
			 */
			String PATH = "path";

			/**
			 * Path of the folder relative to the root of the web application, e.g.
			 * <code>/WEB-INF/data/</code>.
			 */
			@Name(PATH)
			@Mandatory
			String getPath();
		}
	}

	private static final char SEPARATOR = '/';

	private final List<String> _readable;

	private final List<String> _writable;

	/**
	 * Creates a {@link ResourceAccess}.
	 * 
	 * @param config
	 *        The accessible folders.
	 * @throws IllegalArgumentException
	 *         If the path of a configured folder is invalid, see {@link #normalize(String)}.
	 */
	public ResourceAccess(Config config) {
		_readable = prefixes(config.getReadable());
		_writable = prefixes(config.getWritable());
	}

	/**
	 * The {@link ResourceAccess} with the {@link Config} of the application.
	 */
	public static ResourceAccess getInstance() {
		return new ResourceAccess(ApplicationConfig.getInstance().getConfig(Config.class));
	}

	private static List<String> prefixes(List<Config.Folder> folders) {
		List<String> result = new ArrayList<>(folders.size());
		for (Config.Folder folder : folders) {
			String path = normalize(folder.getPath());
			if (path == null) {
				throw new IllegalArgumentException(
					"Invalid resource folder '" + folder.getPath() + "' at " + folder.location() + ".");
			}
			// The trailing separator makes the prefix match whole path segments only.
			result.add(path.length() == 1 ? path : path + SEPARATOR);
		}
		return result;
	}

	/**
	 * Whether the resource with the given path may be read.
	 * 
	 * @param path
	 *        The path of a resource relative to the root of the web application.
	 */
	public boolean isReadable(String path) {
		return isBelow(_readable, path);
	}

	/**
	 * Whether the resource with the given path may be written.
	 * 
	 * @param path
	 *        The path of a resource relative to the root of the web application.
	 */
	public boolean isWritable(String path) {
		return isBelow(_writable, path);
	}

	/**
	 * Whether the resource with the given path can be written back to the development checkout of
	 * the application.
	 * 
	 * <p>
	 * This requires that the resource {@link #isWritable(String) may be written}, that it exists as
	 * file in the checkout, and that the application is not {@link Environment#isDeployed()
	 * deployed}.
	 * </p>
	 * 
	 * @param path
	 *        The path of a resource relative to the root of the web application.
	 */
	public boolean isEditable(String path) {
		// In a deployed application, the file manager resolves files of the expanded web archive.
		if (Environment.isDeployed() || !isWritable(path)) {
			return false;
		}
		File file = FileManager.getInstance().getIDEFileOrNull(normalize(path));
		return file != null && file.isFile();
	}

	private static boolean isBelow(List<String> prefixes, String path) {
		String normalized = normalize(path);
		if (normalized == null) {
			return false;
		}
		for (String prefix : prefixes) {
			if (normalized.length() > prefix.length() && normalized.startsWith(prefix)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Converts the given resource path to its canonical form.
	 * 
	 * <p>
	 * The result starts with a slash, uses slashes as only separators, and has neither empty,
	 * <code>.</code> or <code>..</code> segments nor a trailing slash (except for the root folder
	 * itself).
	 * </p>
	 * 
	 * @param path
	 *        The path of a resource relative to the root of the web application.
	 * @return The canonical path, or <code>null</code> if the given path is empty, leaves the web
	 *         application, or contains a percent sign or a control character. A percent sign is not
	 *         accepted, because a servlet container may decode the path during lookup, so that
	 *         <code>%2e%2e</code> would leave the checked folder.
	 */
	public static String normalize(String path) {
		if (path == null || path.isBlank()) {
			return null;
		}
		if (path.chars().anyMatch(ch -> ch == '%' || Character.isISOControl(ch))) {
			return null;
		}

		List<String> segments = new ArrayList<>();
		for (String segment : path.replace('\\', SEPARATOR).split("/")) {
			switch (segment) {
				case "":
				case ".":
					break;
				case "..":
					if (segments.isEmpty()) {
						return null;
					}
					segments.remove(segments.size() - 1);
					break;
				default:
					segments.add(segment);
			}
		}
		return SEPARATOR + String.join("/", segments);
	}

}
