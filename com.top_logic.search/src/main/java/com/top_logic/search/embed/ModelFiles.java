/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.embed;

import java.util.Map;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;

/**
 * The files of a model that an embedder reads from a directory of the server, and where they are
 * downloaded from.
 *
 * <p>
 * The configuration of an embedder that runs its model in this process extends this interface. The
 * files are part of no jar: an embedder whose files are missing cannot be created. The
 * {@link ModelDownloader} tells from this description alone, without the embedder, whether the
 * files are installed, and downloads them.
 * </p>
 */
public interface ModelFiles extends ConfigurationItem {

	/** Configuration name of {@link #getModelDir()}. */
	String MODEL_DIR = "model-dir";

	/** Configuration name of {@link #getFiles()}. */
	String FILES = "files";

	/**
	 * The directory with the files of the model; aliases like {@code %VAR_PATH%} are resolved.
	 *
	 * <p>
	 * Each node of a cluster reads the files from its own directory. A node whose directory is not
	 * shared with the others needs its own copy.
	 * </p>
	 *
	 * @see #MODEL_DIR
	 */
	@Name(MODEL_DIR)
	@Mandatory
	String getModelDir();

	/**
	 * The files of the model in {@link #getModelDir()}, by file name.
	 *
	 * <p>
	 * An application points an entry to a mirror by naming it with another
	 * {@link ModelFile#getUrl() URL}.
	 * </p>
	 *
	 * @see #FILES
	 */
	@Name(FILES)
	@EntryTag("file")
	@Key(NamedConfigMandatory.NAME_ATTRIBUTE)
	Map<String, ModelFile> getFiles();

	/**
	 * One file of a model: its {@link #getName() name} in the model directory - a plain file name
	 * without a directory -, where it is downloaded from, and its checksum.
	 */
	interface ModelFile extends NamedConfigMandatory {

		/** Configuration name of {@link #getUrl()}. */
		String URL = "url";

		/** Configuration name of {@link #getSha256()}. */
		String SHA256 = "sha256";

		/**
		 * The address the file is downloaded from; redirects are followed.
		 *
		 * @see #URL
		 */
		@Name(URL)
		@Mandatory
		String getUrl();

		/**
		 * The SHA-256 checksum of the file in hexadecimal digits.
		 *
		 * <p>
		 * A downloaded file is installed only when it has this checksum; an installed file with
		 * another one is downloaded again.
		 * </p>
		 *
		 * @see #SHA256
		 */
		@Name(SHA256)
		@Mandatory
		String getSha256();
	}

}
