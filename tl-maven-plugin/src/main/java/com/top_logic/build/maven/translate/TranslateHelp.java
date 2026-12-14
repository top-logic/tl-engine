/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.translate;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

import com.top_logic.tools.resources.translate.deepl.DeepLTranslator;

/**
 * Maven goal to translate the Markdown pages of the online help of an application.
 *
 * <p>
 * The pages of the {@link #sourceLanguage} folder of the {@link #helpDir} are translated to the
 * folder of each {@link #targetLanguages target language}. A missing target page is created, a
 * target page translated from an older version of its source page is translated again, a target
 * page maintained by hand is left as it is, see {@link HelpTranslation}.
 * </p>
 *
 * <p>
 * Without a help folder, the goal does nothing. Without an API key, it reports the pages that need
 * a translation and leaves them out.
 * </p>
 */
@Mojo(name = "translate-help", threadSafe = true, defaultPhase = LifecyclePhase.GENERATE_RESOURCES)
public class TranslateHelp extends AbstractTextTranslateMojo {

	/**
	 * XML elements that never split a sentence: the elements standing for Markdown source.
	 */
	private static final List<String> NON_SPLITTING_TAGS =
		List.of(MarkdownTranslation.WRAPPER_TAG, MarkdownTranslation.ATOMIC_TAG);

	/**
	 * The help folder, containing a folder per language.
	 */
	@Parameter(defaultValue = "${project.basedir}/src/main/webapp/WEB-INF/help", property = "tl.help.dir")
	private File helpDir;

	/**
	 * The language whose pages are translated, the name of its folder in the {@link #helpDir}.
	 */
	@Parameter(defaultValue = "en", property = "tl.help.sourceLanguage")
	private String sourceLanguage;

	/**
	 * Comma-separated languages to translate to.
	 *
	 * <p>
	 * If not given, the pages are translated to each language that has a folder in the
	 * {@link #helpDir}.
	 * </p>
	 */
	@Parameter(property = "tl.deepl.targetLanguages")
	private String targetLanguages;

	/**
	 * When set to <code>true</code>, no translation is performed.
	 */
	@Parameter(defaultValue = "false", property = "tl.deepl.skip")
	private boolean skip;

	@Override
	public void execute() throws MojoExecutionException {
		if (skip) {
			getLog().info("Skipped help translation.");
			return;
		}

		File sourceDir = new File(helpDir, sourceLanguage);
		if (!sourceDir.isDirectory()) {
			getLog().debug("No help to translate, does not exist: " + sourceDir);
			return;
		}

		try {
			HelpTranslation help = new HelpTranslation(helpDir, sourceLanguage, getLog());
			List<String> languages = isEmpty(targetLanguages) ? help.getTargetLanguages() : split(targetLanguages);

			Map<String, List<String>> pagesByLanguage = new LinkedHashMap<>();
			int pageCount = 0;
			for (String language : languages) {
				if (language.isEmpty() || language.equals(sourceLanguage)) {
					continue;
				}
				List<String> pages = help.pagesToTranslate(language);
				if (!pages.isEmpty()) {
					pagesByLanguage.put(language, pages);
					pageCount += pages.size();
				}
			}
			if (pagesByLanguage.isEmpty()) {
				getLog().info("Help translations of " + sourceDir + " are up to date.");
				return;
			}

			if (isEmpty(getApiKey())) {
				List<String> missing = new ArrayList<>();
				pagesByLanguage.forEach((language, pages) -> pages.forEach(page -> missing.add(language + "/" + page)));
				getLog().info("Skipping help translation, no API key provided. " + pageCount
					+ " page(s) need a translation: " + String.join(", ", missing));
				return;
			}

			initTranslator();
			for (Map.Entry<String, List<String>> entry : pagesByLanguage.entrySet()) {
				help.translate(_translator, entry.getKey(), entry.getValue());
			}
		} catch (IOException ex) {
			throw new MojoExecutionException("Help translation failed.", ex);
		}
	}

	@Override
	protected void initTranslator(DeepLTranslator.Builder builder) throws MojoExecutionException {
		super.initTranslator(builder);
		builder.setTagHandling(true);
		builder.setOutlineDetection(false);
		builder.setSplittingTags(List.of(HelpTranslation.UNIT_TAG));
		builder.setNonSplittingTags(NON_SPLITTING_TAGS);
	}

}
