/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.translate;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.Parameter;

import com.top_logic.tools.resources.translate.deepl.DeepLTranslator;
import com.top_logic.tools.resources.translate.deepl.DeepLTranslator.GlossaryContent;

/**
 * Base class for goals translating texts with the DeepL API, using glossaries.
 *
 * <p>
 * A glossary configured for a translation direction must be available: if a glossary file cannot
 * be uploaded, or a glossary given by name does not exist at DeepL, the translation fails.
 * </p>
 */
public abstract class AbstractTextTranslateMojo extends AbstractTranslateMojo {

	/**
	 * Glossaries to use for translation directions.
	 * 
	 * <p>
	 * A semicolon-separated list of glossary specifications in the form
	 * <code>de:en:glossary-name</code> or <code>de:en:path/glossary-name.tsv</code>.
	 * </p>
	 *
	 * <p>
	 * A specification ending with {@link GlossaryFile#EXTENSION} names a UTF-8 encoded glossary
	 * file in tab-separated values format. A relative path is resolved against the base directory
	 * of the project. Before the first translation in its direction, the glossary is uploaded to
	 * DeepL under its file name extended by a checksum of its contents, unless DeepL already has a
	 * glossary of this name, see
	 * {@link DeepLTranslator#ensureGlossary(String, String, String, String)}.
	 * </p>
	 *
	 * <p>
	 * Any other specification names a glossary maintained at DeepL.
	 * </p>
	 */
	@Parameter(property = "glossaries")
	private String glossaries;

	/**
	 * Number of days after which a glossary uploaded for an earlier contents of a glossary file is
	 * deleted at DeepL.
	 *
	 * <p>
	 * If not given, {@link DeepLTranslator#DEFAULT_GLOSSARY_MAX_AGE} applies.
	 * </p>
	 *
	 * @see #glossaries
	 */
	@Parameter(property = "tl.deepl.glossaryMaxAgeDays")
	private Integer glossaryMaxAgeDays;

	/**
	 * The base directory of the project, against which relative {@link #glossaries glossary
	 * files} are resolved.
	 */
	@Parameter(defaultValue = "${project.basedir}", readonly = true)
	private File basedir;

	@Override
	protected void initTranslator(DeepLTranslator.Builder builder) throws MojoExecutionException {
		super.initTranslator(builder);

		Map<String, Map<String, String>> nameIndex = new HashMap<>();
		Map<String, Map<String, GlossaryContent>> contentIndex = new HashMap<>();
		indexGlossaries(nameIndex, contentIndex);
		builder.setGlossaries(nameIndex);
		builder.setGlossaryContents(contentIndex);
		builder.setGlossariesRequired(true);
		if (glossaryMaxAgeDays != null) {
			builder.setGlossaryMaxAge(Duration.ofDays(glossaryMaxAgeDays));
		}
	}

	private void indexGlossaries(Map<String, Map<String, String>> nameIndex,
			Map<String, Map<String, GlossaryContent>> contentIndex) throws MojoExecutionException {
		if (glossaries == null) {
			return;
		}
		for (String glossary : glossaries.trim().split("\\s*;\\s*")) {
			String glossarySpec = glossary.trim();
			if (glossarySpec.isEmpty()) {
				continue;
			}
			// At most three parts, a file path may contain a colon.
			String[] parts = glossarySpec.split("\\s*:\\s*", 3);
			if (parts.length != 3) {
				getLog().warn("Invalid glossary specification: " + glossary);
				continue;
			}
			String source = parts[0];
			String target = parts[1];
			String spec = parts[2];
			if (GlossaryFile.isFile(spec)) {
				File file = resolve(spec);
				GlossaryContent content =
					new GlossaryContent(GlossaryFile.baseName(file), GlossaryFile.read(file, StandardCharsets.UTF_8));
				contentIndex.computeIfAbsent(source, x -> new HashMap<>()).put(target, content);
				nameIndex.getOrDefault(source, new HashMap<>()).remove(target);
			} else {
				nameIndex.computeIfAbsent(source, x -> new HashMap<>()).put(target, spec);
				contentIndex.getOrDefault(source, new HashMap<>()).remove(target);
			}
		}
	}

	private File resolve(String path) {
		File file = new File(path);
		if (file.isAbsolute() || basedir == null) {
			return file;
		}
		return new File(basedir, path);
	}

	/**
	 * The entries of the given comma-separated list, without surrounding white space.
	 */
	static List<String> split(String str) {
		return Arrays.asList(str.split(",")).stream().map(String::trim).collect(Collectors.toList());
	}

}
