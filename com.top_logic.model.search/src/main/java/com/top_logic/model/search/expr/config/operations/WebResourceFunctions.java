/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import com.top_logic.basic.FileManager;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataSourceProxy;
import com.top_logic.util.ResourceAccess;
import com.top_logic.util.error.TopLogicException;

/**
 * TL-Script functions accessing the resources of the web application.
 *
 * <p>
 * A resource is a file of the web application, for example an image, a template or a data file. Its
 * path is relative to the root of the web application, such as <code>/images/logo.png</code>. A
 * resource provided by several modules of the application is read in its effective version, the one
 * of the module that overrides all others.
 * </p>
 *
 * <p>
 * Only resources in the folders released by {@link com.top_logic.util.ResourceAccess.Config} are
 * accessible, neither other resources of the web application nor other files of the server.
 * </p>
 */
@ScriptPrefix("web")
public class WebResourceFunctions extends TLScriptFunctions {

	/**
	 * The resource of the web application with the given path as binary value.
	 *
	 * <p>
	 * The name of the result is the file name of the resource, its content type is determined from
	 * the file name extension, for example <code>image/svg+xml</code> for an SVG image, or
	 * {@link BinaryData#CONTENT_TYPE_OCTET_STREAM} for an unknown extension.
	 * </p>
	 *
	 * <p>
	 * Only resources in a folder released for reading are accessible, by default those below
	 * <code>/WEB-INF/data/</code> and <code>/images/</code>. The application can release further
	 * folders in its configuration. Any other path is an error.
	 * </p>
	 *
	 * <p>
	 * Example: <code>webResource("/images/logo.png")</code>
	 * </p>
	 *
	 * @param path
	 *        The path of the resource relative to the root of the web application.
	 * @return The contents of the resource, or <code>null</code> if no path is given, the
	 *         resource does not exist, or the path names a folder.
	 */
	@Label("Resource of the web application")
	@RequiresOperation(FunctionOperations.ADMINISTRATION)
	@SideEffectFree
	public static BinaryData resource(@Mandatory String path) {
		if (path == null) {
			return null;
		}
		String resource = ResourceAccess.normalize(path);
		if (!ResourceAccess.getInstance().isReadable(resource)) {
			throw new TopLogicException(I18NConstants.ERROR_WEB_RESOURCE_NOT_READABLE__PATH.fill(path));
		}

		FileManager fileManager = FileManager.getInstance();
		BinaryData data = fileManager.getDataOrNull(resource);
		if (data == null || isFolder(fileManager, resource)) {
			return null;
		}

		String fileName = FileUtilities.getFilenameOfResource(resource);
		return new BinaryDataSourceProxy(data) {
			@Override
			public String getName() {
				return fileName;
			}
		};
	}

	/**
	 * Whether the given path names a folder, which the {@link FileManager} lists in its parent folder
	 * with a trailing separator.
	 */
	private static boolean isFolder(FileManager fileManager, String resource) {
		String fileName = FileUtilities.getFilenameOfResource(resource);
		String parent = resource.substring(0, resource.length() - fileName.length());
		return fileManager.getResourcePaths(parent).contains(resource + FileUtilities.PATH_SEPARATOR);
	}

	/**
	 * Whether the resource of the web application with the given path can be written back to the
	 * development checkout of the application.
	 *
	 * <p>
	 * This is the case if the application runs in a development checkout that contains the resource
	 * as a file, and the resource is in a folder released for writing, by default those below
	 * <code>/WEB-INF/data/</code>. In a deployed application, no resource can be written back.
	 * </p>
	 *
	 * <p>
	 * The function can be used to offer a command for writing a resource in the development checkout
	 * only.
	 * </p>
	 *
	 * <p>
	 * Example: <code>webResourceEditable("/WEB-INF/data/contacts.objects.xml")</code>
	 * </p>
	 *
	 * @param path
	 *        The path of the resource relative to the root of the web application.
	 * @return Whether the resource can be written back. <code>false</code>, if no path is given, the
	 *         resource does not exist, or its folder is not released for writing.
	 */
	@Label("Web resource can be written back")
	@SideEffectFree
	public static boolean resourceEditable(@Mandatory String path) {
		return ResourceAccess.getInstance().isEditable(path);
	}

}
