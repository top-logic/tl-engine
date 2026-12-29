/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.view;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.layout.view.command.ViewExecutabilityRule;
import com.top_logic.search.SearchIndexService;
import com.top_logic.search.embed.ModelDownloader;
import com.top_logic.search.embed.ModelFiles;
import com.top_logic.tool.execution.ExecutableState;

/**
 * {@link ViewExecutabilityRule} for a command installing the model files of the embedder the
 * search index selects.
 *
 * <p>
 * The command is hidden when the search index is not active or its selected embedder reads no
 * {@link ModelFiles model files}, and disabled when all of them are installed. It decides by the
 * files on the disk, not by its input, so the command takes the channels that change after an
 * installation as inputs - the job state and the services written by a restart - to be decided
 * anew.
 * </p>
 *
 * @see ModelDownloader#isInstalled()
 */
public class ModelFilesMissing implements ViewExecutabilityRule {

	/**
	 * Configuration of {@link ModelFilesMissing}.
	 */
	@TagName(Config.TAG_NAME)
	public interface Config extends ViewExecutabilityRule.Config {

		/** The tag of the rule in an <code>executability</code>. */
		String TAG_NAME = "model-files-missing";

		@Override
		@ClassDefault(ModelFilesMissing.class)
		Class<? extends ViewExecutabilityRule> getImplementationClass();
	}

	/**
	 * Creates a {@link ModelFilesMissing} from configuration.
	 */
	@CalledByReflection
	public ModelFilesMissing(InstantiationContext context, Config config) {
		// No configuration needed.
	}

	@Override
	public ExecutableState isExecutable(Object input) {
		if (!SearchIndexService.Module.INSTANCE.isActive()) {
			return ExecutableState.NOT_EXEC_HIDDEN;
		}
		return state(SearchIndexService.getInstance().modelDownloader());
	}

	/**
	 * The state of a command installing the files of the given downloader.
	 *
	 * @param downloader
	 *        The downloader of the model files, <code>null</code> for an embedder without model
	 *        files.
	 */
	static ExecutableState state(ModelDownloader downloader) {
		if (downloader == null) {
			return ExecutableState.NOT_EXEC_HIDDEN;
		}
		if (downloader.isInstalled()) {
			return ExecutableState.createDisabledState(I18NConstants.MODEL_FILES_INSTALLED);
		}
		return ExecutableState.EXECUTABLE;
	}

}
