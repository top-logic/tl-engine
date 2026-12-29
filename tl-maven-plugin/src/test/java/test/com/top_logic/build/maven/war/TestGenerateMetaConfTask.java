/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.build.maven.war;

import static org.junit.Assert.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.apache.maven.plugin.logging.SystemStreamLog;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com.top_logic.basic.core.workspace.MetaConfEntry;
import com.top_logic.basic.core.workspace.ModuleLayoutConstants;
import com.top_logic.build.maven.war.WarContext;
import com.top_logic.build.maven.war.tasks.GenerateMetaConfTask;

/**
 * Test case for {@link GenerateMetaConfTask}.
 */
public class TestGenerateMetaConfTask {

	/** Folder with the modules and the created web application. */
	@Rule
	public TemporaryFolder _tmp = new TemporaryFolder();

	/**
	 * The {@link MetaConfEntry#requiredConfig() condition} of an entry is kept, exclusion matches
	 * the name of the configuration file.
	 */
	@Test
	public void testConditions() throws IOException {
		Path base = module("base",
			"# Comment\nbase.xml\nbase-ext.config.xml  if-exists  ext.config.xml\n"
				+ "excluded.config.xml if-exists ext.config.xml\n");
		Path ext = module("ext", "base.xml\nbase-ext.config.xml if-exists ext.config.xml\next.config.xml\n");
		Path webapp = module("webapp", "");

		new GenerateMetaConfTask(new String[] { "excluded\\.config\\.xml" }, new String[] { "addon.xml" })
			.run(new WarContext(new SystemStreamLog(), webapp, List.of(ext, base)));

		assertEquals(
			List.of("base.xml", "base-ext.config.xml if-exists ext.config.xml", "ext.config.xml", "addon.xml"),
			Files.readAllLines(webapp.resolve(ModuleLayoutConstants.META_CONF_PATH)));
	}

	private Path module(String name, String metaConf) throws IOException {
		Path root = _tmp.newFolder(name).toPath();
		Path file = root.resolve(ModuleLayoutConstants.META_CONF_PATH);
		Files.createDirectories(file.getParent());
		Files.writeString(file, metaConf);
		return root;
	}

}
