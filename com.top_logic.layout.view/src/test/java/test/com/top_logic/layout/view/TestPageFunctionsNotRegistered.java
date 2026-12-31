/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view;

import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.model.search.expr.config.SearchBuilder;

/**
 * Checks that the methods only a single page of this module needs are no TL-Script functions, while
 * the functions of general use beside them are.
 */
public class TestPageFunctionsNotRegistered extends TestCase {

	/** Prefixes no function name starts with. */
	private static final List<String> NO_PREFIXES = List.of("securityGrants", "effectiveAccess");

	/** Names of what only a page of the administration, the settings or the documentation window needs. */
	private static final List<String> PAGE_ONLY = List.of(
		"sqlTableSuggestions", "sqlColumnLabel", "sqlText", "sqlRemember", "sqlHistoryNumber",
		"sqlHistoryKind", "sqlHistoryStatement", "secretStatus", "environmentSection",
		"environmentSectionCompare", "configVariableEditValue", "databaseDefaultCompactionDate",
		"databaseCompactionInfo", "schedulerService", "serviceCategoryCompare",
		"serviceCategoryTooltip", "serviceHasSettings", "serviceConfiguration",
		"serviceConfigurationEditable", "reloadableLabel", "reloadableLabels", "reloadableReport",
		"docsSource", "connectionPermissions", "connectionRevokeConsequence",
		"accessTokenPreselectedPermissions");

	/** Functions a script calls. */
	private static final List<String> REGISTERED = List.of(
		"sqlQuery", "sqlUpdate", "sqlSimulate", "sqlTables", "sqlIsQuery", "sqlColumns", "sqlRows",
		"sqlColumnName", "sqlColumnType", "sqlValue", "sqlMessage", "secretReferences", "secretService",
		"secretPath", "secretKind", "secretReference", "secretResolvedBy", "secretMessage",
		"secretAvailable", "secretMissing", "secretOptional", "secretStoreProblem",
		"secretRemoveProblem", "secretStorable", "secretRemovable", "secretStore", "secretRemove", "environmentEntries",
		"environmentName", "environmentValue", "environmentSource", "environmentVariable",
		"environmentStoreProblem", "environmentRemoveProblem", "environmentStore", "environmentRemove",
		"configVariableDefinitions", "configVariableName", "configVariableEnvironmentNames",
		"configVariableDefinition", "configVariableSource", "configVariableValue",
		"configVariableDefaultValue", "configVariableStoredValue", "configVariableChangePending",
		"configVariableStoreProblem", "configVariableRemoveProblem", "configVariableStorable",
		"configVariableRemovable", "configVariableStore", "configVariableRemove",
		"configVariableStoredValuesFile", "databaseDump", "databaseCheckMaintenance",
		"databaseCompactionRevision", "databaseAnalyzeHistory", "databaseCompactHistory",
		"databaseDumpInfo", "databaseDumpToSql", "databaseDumpToLoaderScript", "databaseReplaceData",
		"databaseRestartPersistency", "schedulerSnapshot", "schedulerChildren", "schedulerLabel",
		"schedulerName", "schedulerTopLevel", "schedulerState", "schedulerActive",
		"schedulerActiveOverride", "schedulerSchedule", "schedulerLastRun", "schedulerNextRun",
		"schedulerLastResult", "schedulerRunning", "schedulerExecution", "schedulerClusterLock",
		"schedulerClusterLockReleasable", "schedulerImplementation", "schedulerByName",
		"schedulerNodeLocal", "schedulerPersistent", "schedulerNeedsMaintenanceMode",
		"schedulerConfiguration", "schedulerResults", "schedulerResultType", "schedulerResultKind",
		"schedulerResultStart", "schedulerResultEnd", "schedulerResultDuration",
		"schedulerResultClusterNode", "schedulerResultMessage", "schedulerResultWarnings",
		"schedulerResultException", "schedulerResultLogFile", "serviceList", "serviceStatus",
		"serviceCategory", "serviceModule", "serviceLabel", "serviceName", "serviceByName",
		"serviceActive", "serviceInstanceOf", "serviceDependents", "serviceConfigurationStored",
		"serviceConfigurationChanged", "reloadableOfService", "reloadableReload", "reloadableFailed",
		"docsDevRoot", "docsHelpRoot", "docsHasHelp", "docsContents", "docsChildren", "docsParent",
		"docsGet", "docsTitle", "docsRouteKey", "docsByRouteKey", "docsHtml", "docsResource",
		"connectionRevoke", "accessTokenPermissions", "accessTokenPermissionCategories",
		"accessTokenCreate", "accessTokenInvitation", "accessTokenRevoke");

	/** Asks the {@link SearchBuilder} for the names. */
	public void testRegistration() {
		List<String> functions = SearchBuilder.getInstance().getMethodNames();
		assertEquals(List.of(), PAGE_ONLY.stream().filter(functions::contains).toList());
		assertEquals(List.of(), REGISTERED.stream().filter(name -> !functions.contains(name)).toList());
		for (String prefix : NO_PREFIXES) {
			assertEquals(List.of(), functions.stream().filter(name -> name.startsWith(prefix)).toList());
		}
	}

	/** The suite of tests. */
	public static Test suite() {
		return TLTestSetup.createTLTestSetup(ServiceTestSetup.createSetup(
			new TestSuite(TestPageFunctionsNotRegistered.class), TypeIndex.Module.INSTANCE,
			SearchBuilder.Module.INSTANCE));
	}

}
