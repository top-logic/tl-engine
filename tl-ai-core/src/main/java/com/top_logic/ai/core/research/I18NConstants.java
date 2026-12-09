/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.research;

import com.top_logic.basic.i18n.I18NConstantsBase;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;

/**
 * I18N constants of the document a research report is kept as, which a person reads.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * The line under a research report's title.
	 *
	 * @en Research report, {0}
	 * @de Recherchebericht, {0}
	 */
	public static ResKey1 REPORT_META__DATE;

	/**
	 * The effort of a quick research.
	 *
	 * @en Quick research
	 * @de Schnelle Recherche
	 */
	public static ResKey EFFORT_QUICK;

	/**
	 * The effort of a standard research.
	 *
	 * @en Standard research
	 * @de Standard-Recherche
	 */
	public static ResKey EFFORT_STANDARD;

	/**
	 * The effort of a deep research.
	 *
	 * @en Deep research
	 * @de Gründliche Recherche
	 */
	public static ResKey EFFORT_DEEP;

	/**
	 * The status of a research report that answers its question.
	 *
	 * @en Complete
	 * @de Vollständig
	 */
	public static ResKey COMPLETE;

	/**
	 * The status of a research report that does not answer everything.
	 *
	 * @en Partial: the research stopped before it had answered everything.
	 * @de Unvollständig: Die Recherche hat aufgehört, bevor sie alles beantwortet hatte.
	 */
	public static ResKey PARTIAL;

	/**
	 * The heading of the sources a research report cites.
	 *
	 * @en Sources
	 * @de Quellen
	 */
	public static ResKey SOURCES;

	/**
	 * When a source of a research report was read.
	 *
	 * @en Read {0}
	 * @de Gelesen am {0}
	 */
	public static ResKey1 READ_AT__DATE;

	/**
	 * The heading of the findings of a research report.
	 *
	 * @en Findings
	 * @de Befunde
	 */
	public static ResKey FINDINGS;

	static {
		initConstants(I18NConstants.class);
	}
}
