/*
 * SPDX-FileCopyrightText: 2023 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.translate;

import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;

import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

/**
 * Maven goal to upload a glossary.
 */
@Mojo(name = "upload-glossary", inheritByDefault = false)
public class UploadGlossary extends AbstractTranslateMojo {

	/**
	 * The glossary file to upload.
	 */
	@Parameter(property = "file", required = true)
	private File file;

	/**
	 * The character encoding of the glossary file.
	 */
	@Parameter(property = "charset", defaultValue = "utf-8")
	private String charset;

	@Override
	public void execute() throws MojoExecutionException, MojoFailureException {
		initTranslator();

		if (!file.exists()) {
			throw new MojoExecutionException("Glossary does not exist: " + file.getAbsolutePath());
		}

		if (file.isDirectory()) {
			for (File glossary : file.listFiles(f -> GlossaryFile.isFile(f.getName()))) {
				upload(glossary);
			}
		} else {
			upload(file);
		}
	}

	private void upload(File glossary) throws MojoExecutionException {
		String name = GlossaryFile.baseName(glossary);
		int targetIndex = name.lastIndexOf('-');
		int sourceIndex = name.lastIndexOf('-', targetIndex - 1);

		String source = name.substring(sourceIndex + 1, targetIndex);
		String target = name.substring(targetIndex + 1);

		getLog().info("Uploading '" + name + "' (" + source + "-" + target + ") from: " + glossary.getAbsolutePath());

		String contents = GlossaryFile.read(glossary, Charset.forName(charset));

		try {
			_translator.createGlossary(source, target, name, contents);
		} catch (IOException ex) {
			throw new MojoExecutionException("Glossary upload failed.", ex);
		}
	}

}
