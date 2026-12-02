/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.boundsec.manager.coverage;

import java.io.File;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.element.util.ElementWebTestSetup;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.Protocol;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.XMLProperties;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.constraint.check.ConstraintChecker;
import com.top_logic.basic.config.constraint.check.ConstraintFailure;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.module.TypedRuntimeModule.ModuleConfiguration;
import com.top_logic.element.boundsec.manager.ElementAccessManager;
import com.top_logic.element.boundsec.manager.coverage.SecurityCoverageCheck;
import com.top_logic.element.boundsec.manager.coverage.SecurityDefinitionEditor;
import com.top_logic.element.boundsec.manager.rule.config.NavigationRuleConfig;
import com.top_logic.element.boundsec.manager.rule.config.PathElementConfig;
import com.top_logic.element.boundsec.manager.rule.config.RoleRuleConfig;
import com.top_logic.layout.admin.component.TLServiceUtils;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.annotate.security.AccessGrant;
import com.top_logic.model.annotate.security.AccessRule;
import com.top_logic.model.annotate.security.OperationDeclaration;
import com.top_logic.model.annotate.security.RoleConfig;
import com.top_logic.model.security.AccessParentConfig;
import com.top_logic.model.security.AccessParentDefinition;
import com.top_logic.model.security.AnyOfAccessParent;
import com.top_logic.model.security.ContainerAccessParent;
import com.top_logic.model.security.RefererAccessParent;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.model.security.SecurityConfigurationService.ModelAccessRights;
import com.top_logic.model.security.SecurityConfigurationService.TLClassAccessRights;
import com.top_logic.model.security.SecurityConfigurationService.TLModuleAccessRights;
import com.top_logic.model.security.SecurityConfigurationService.TypeBasedAccessRights;
import com.top_logic.model.security.SelfAccessParent;
import com.top_logic.model.util.TLModelPartRef;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.CommandGroupReference;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.util.Resources;
import com.top_logic.util.autoconf.InAppServiceConfigStore;

/**
 * Test for the {@link SecurityDefinitionEditor} against the model module
 * {@code TestSecurityCoverage} of the element test application.
 *
 * <p>
 * The editor works on two temporary files instead of the autoconf folder of the test application,
 * so that a test never changes the configuration the running services were started with.
 * </p>
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
@SuppressWarnings("javadoc")
public class TestSecurityDefinitionEditor extends BasicTestCase {

	/** Name of the analyzed test model module. */
	private static final String MODULE = "TestSecurityCoverage";

	/** Type contained in exactly one composition. */
	private static final String SINGLE_CONTAINED = MODULE + ":SingleContained";

	/** Type marked internal. */
	private static final String INTERNAL = MODULE + ":Internal";

	/** Module marked internal. */
	private static final String INTERNAL_MODULE = "TestSecurityCoverageInternal";

	/** Type of {@link #INTERNAL_MODULE}. */
	private static final String IN_INTERNAL_MODULE = INTERNAL_MODULE + ":InModule";

	/** Type whose access parent the test application configures. */
	private static final String EXPLICIT_PART = MODULE + ":ExplicitPart";

	/** The composition {@link #EXPLICIT_PART} delegates to. */
	private static final String EXPLICIT_PART_REFERENCE = MODULE + ":Covered#explicitParts";

	/** Type delegating Read to its access parent only. */
	private static final String RESTRICTED_LINKED = MODULE + ":RestrictedLinked";

	/** Type without a role source and without a container. */
	private static final String ORPHAN = MODULE + ":Orphan";

	/** The composition a role parent rule of this test navigates backwards. */
	private static final String CONTAINER_REFERENCE = MODULE + ":Container#singles";

	/** Id of the role parent rule this test stores for {@link #SINGLE_CONTAINED}. */
	private static final String PARENT_RULE_ID = "SingleContained_roleParent";

	/** Id of the role parent rule the test application defines. */
	private static final String BASE_PARENT_ID = "TestSecurityCoverage_childOfCovered";

	/** The type {@link #BASE_PARENT_ID} applies to. */
	private static final String CHILD_OF_COVERED = MODULE + ":ChildOfCovered";

	/** Id of the role rule the test application defines. */
	private static final String BASE_ROLE_RULE_ID = "TestSecurityCoverage_covered";

	/** The role {@link #BASE_ROLE_RULE_ID} delivers. */
	private static final String READER_ROLE = MODULE + ".Reader";

	/** Type whose access rights in the test application declare an operation. */
	private static final String WITH_OPERATIONS = MODULE + ":WithOperations";

	/** An operation the test application declares for some types. */
	private static final String SHOW_OPERATION = "TestCoverageShow";

	/** Id of a role parent rule a later version of the base configuration adds. */
	private static final String LATER_BASE_PARENT_ID = "TestSecurityCoverage_later";

	/** The access manager the element test application runs. */
	private static final String ACCESS_MANAGER_CLASS =
		"com.top_logic.element.boundsec.manager.StorageAccessManager";

	/**
	 * The access manager configuration of the underlying configuration layers, in the same shape as
	 * {@code element.test.config.xml} defines it.
	 */
	private static final String BASE_CONFIG = """
			<application>
				<services>
					<config service-class="com.top_logic.tool.boundsec.manager.AccessManager">
						<instance class="%s">
							<security-parents>
								<rule
									id="%s"
									inherit="true"
									meta-element="%s"
								>
									<path>
										<step
											attribute="%s"
											inverse="true"
										/>
									</path>
								</rule>
							</security-parents>
						</instance>
					</config>
				</services>
			</application>
			""".formatted(ACCESS_MANAGER_CLASS, BASE_PARENT_ID, CHILD_OF_COVERED, MODULE + ":Covered#children");

	/**
	 * A configuration layer of a later version of the base configuration adding a role parent rule.
	 */
	private static final String LATER_BASE_CONFIG = """
			<?xml version="1.0" encoding="utf-8" ?>
			<application xmlns:config="http://www.top-logic.com/ns/config/6.0">
				<services>
					<config service-class="com.top_logic.tool.boundsec.manager.AccessManager">
						<instance class="%s">
							<security-parents>
								<rule
									id="%s"
									inherit="true"
									meta-element="%s"
								>
									<path>
										<step
											attribute="%s"
											inverse="true"
										/>
									</path>
								</rule>
							</security-parents>
						</instance>
					</config>
				</services>
			</application>
			""".formatted(ACCESS_MANAGER_CLASS, LATER_BASE_PARENT_ID, SINGLE_CONTAINED, CONTAINER_REFERENCE);

	/**
	 * The access rights of the underlying configuration layers, a module marked internal, in the
	 * same shape as {@code element.test.config.xml} defines them.
	 */
	private static final String BASE_GRANTS = """
			<application>
				<services>
					<config service-class="com.top_logic.model.security.SecurityConfigurationService">
						<instance class="com.top_logic.model.security.SecurityConfigurationService">
							<security-config>
								<module name="%s"
									internal="true"
								/>
							</security-config>
						</instance>
					</config>
				</services>
			</application>
			""";

	/**
	 * The access rights of the underlying configuration layers, a type with an access parent, in
	 * the same shape as {@code element.test.config.xml} defines them.
	 */
	private static final String BASE_ACCESS_PARENT = """
			<application>
				<services>
					<config service-class="com.top_logic.model.security.SecurityConfigurationService">
						<instance class="com.top_logic.model.security.SecurityConfigurationService">
							<security-config>
								<class name="%s">
									<access-parent>
										<container reference="%s"/>
									</access-parent>
								</class>
							</security-config>
						</instance>
					</config>
				</services>
			</application>
			""";

	private SecurityDefinitionEditor _editor;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		File dir = createdCleanTestDir(getName());
		_editor = new SecurityDefinitionEditor(
			new File(dir, InAppServiceConfigStore.fileName(AccessManager.Module.INSTANCE)),
			new File(dir, InAppServiceConfigStore.fileName(SecurityConfigurationService.Module.INSTANCE)));
	}

	@Override
	protected void tearDown() throws Exception {
		_editor = null;

		super.tearDown();
	}

	public void testEmptyStore() throws Exception {
		assertEquals(Collections.emptyList(), _editor.storedRoleParentRules());
		assertEquals(Collections.emptyList(), _editor.storedRoleRules());
		assertEquals(Collections.emptyList(), _editor.storedAccessRights());
		assertEquals(0, _editor.storedRuleCount());
		assertEquals(0, _editor.storedAccessRightsCount());
		assertFalse("Nothing is stored yet.", _editor.isStoredRoleParentRule(PARENT_RULE_ID));
		assertFalse("Nothing is stored yet.", _editor.isStoredRoleRule(BASE_ROLE_RULE_ID));
	}

	public void testPutReplaceRemoveRoleParentRule() throws Exception {
		NavigationRuleConfig rule = newParentRule();
		_editor.putRoleParentRule(rule);

		assertEquals(List.of(PARENT_RULE_ID), parentIds());
		assertTrue(_editor.isStoredRoleParentRule(PARENT_RULE_ID));
		assertEquals(1, _editor.storedRuleCount());

		rule.setInherit(false);
		_editor.putRoleParentRule(rule);
		assertEquals("A rule is replaced by its id, not appended a second time.",
			List.of(PARENT_RULE_ID), parentIds());
		assertFalse("The stored rule carries the edited state.",
			_editor.storedRoleParentRules().get(0).isInherit());

		assertTrue(_editor.removeRoleParentRule(PARENT_RULE_ID));
		assertEquals(Collections.emptyList(), parentIds());
		assertFalse("A rule that is not stored cannot be removed twice.",
			_editor.removeRoleParentRule(PARENT_RULE_ID));
	}

	public void testRemoveBaseRule() throws Exception {
		assertFalse("A rule of the base configuration is not stored.",
			_editor.isStoredRoleParentRule(BASE_PARENT_ID));
		assertTrue("A rule of the base configuration is removed by a removal entry.",
			_editor.removeRoleParentRule(BASE_PARENT_ID));
		assertEquals(Set.of(BASE_PARENT_ID), _editor.removedRoleParentRules());
		assertEquals("A removal entry is no stored rule.", Collections.emptyList(), parentIds());
		assertFalse("A removed rule cannot be removed twice.", _editor.removeRoleParentRule(BASE_PARENT_ID));

		assertTrue(_editor.removeRoleRule(BASE_ROLE_RULE_ID));
		assertEquals(Set.of(BASE_ROLE_RULE_ID), _editor.removedRoleRules());
		assertEquals(Collections.emptyList(), roleRuleIds());
		assertEquals("The removal of the role rule keeps the one of the role parent rule.",
			Set.of(BASE_PARENT_ID), _editor.removedRoleParentRules());

		assertFalse("A rule neither stored nor defined by the base configuration cannot be removed.",
			_editor.removeRoleRule("noSuchRule"));
	}

	/**
	 * A removed rule of the base configuration is dropped when the written file is layered onto the
	 * base configuration, also after another rule has been stored since.
	 */
	public void testRemovedBaseRuleIsDroppedByLayering() throws Exception {
		_editor.removeRoleParentRule(BASE_PARENT_ID);
		_editor.putRoleParentRule(newParentRule());

		assertEquals("Storing another rule keeps the removal.", Set.of(BASE_PARENT_ID),
			_editor.removedRoleParentRules());
		ElementAccessManager.Config merged = accessManagerConfig(overlay(BASE_CONFIG, _editor.getAccessManagerFile()));
		assertEquals(List.of(PARENT_RULE_ID),
			merged.getSecurityParents().getRules().stream().map(NavigationRuleConfig::getId).toList());
	}

	/**
	 * An edited rule of the base configuration is dropped from the stored configuration and removed
	 * from the base configuration.
	 */
	public void testRemoveEditedBaseRule() throws Exception {
		_editor.putRoleParentRule(_editor.editableRoleParentRule(BASE_PARENT_ID));

		assertTrue(_editor.removeRoleParentRule(BASE_PARENT_ID));
		assertEquals(Collections.emptyList(), parentIds());
		assertEquals(Set.of(BASE_PARENT_ID), _editor.removedRoleParentRules());
		ElementAccessManager.Config merged = accessManagerConfig(overlay(BASE_CONFIG, _editor.getAccessManagerFile()));
		assertEquals(Collections.emptyList(), merged.getSecurityParents().getRules());
	}

	/**
	 * Storing a rule under the id of a removed rule of the base configuration drops the removal, which
	 * would remove the stored rule again.
	 */
	public void testStoringARemovedRuleDropsTheRemoval() throws Exception {
		NavigationRuleConfig rule = _editor.editableRoleParentRule(BASE_PARENT_ID);
		_editor.removeRoleParentRule(BASE_PARENT_ID);

		_editor.putRoleParentRule(rule);

		assertEquals(Collections.emptySet(), _editor.removedRoleParentRules());
		ElementAccessManager.Config merged = accessManagerConfig(overlay(BASE_CONFIG, _editor.getAccessManagerFile()));
		assertEquals(List.of(BASE_PARENT_ID),
			merged.getSecurityParents().getRules().stream().map(NavigationRuleConfig::getId).toList());
	}

	public void testEditBaseRoleParentRule() throws Exception {
		NavigationRuleConfig rule = _editor.editableRoleParentRule(BASE_PARENT_ID);
		assertNotNull("The rule of the base configuration is in effect.", rule);
		assertEquals(CHILD_OF_COVERED, rule.getMetaElement());

		rule.setInherit(false);
		_editor.putRoleParentRule(rule);

		assertEquals("The edited rule replaces the base rule under its id.",
			List.of(BASE_PARENT_ID), parentIds());
		assertTrue("Now the rule is stored and can be removed again.",
			_editor.isStoredRoleParentRule(BASE_PARENT_ID));
		assertNull("An unknown rule has no editable copy.", _editor.editableRoleParentRule("noSuchRule"));
	}

	/**
	 * A stored rule is edited in its stored form, not in the one in effect, which stays as it is
	 * until the stored definition is applied.
	 */
	public void testEditStoredRuleEditsTheStoredForm() throws Exception {
		NavigationRuleConfig rule = _editor.editableRoleParentRule(BASE_PARENT_ID);
		assertTrue("The base rule applies to the sub types.", rule.isInherit());
		rule.setInherit(false);
		_editor.putRoleParentRule(rule);

		assertFalse("The stored form is edited.", _editor.editableRoleParentRule(BASE_PARENT_ID).isInherit());
		assertTrue("The rule in effect is unchanged until the stored definition is applied.",
			_editor.effectiveRoleParentRule(BASE_PARENT_ID).isInherit());
		assertNull(_editor.effectiveRoleParentRule("noSuchRule"));
	}

	public void testEditBaseRoleRule() throws Exception {
		RoleRuleConfig rule = _editor.editableRoleRule(BASE_ROLE_RULE_ID);
		assertNotNull("The role rule of the base configuration is in effect.", rule);
		assertEquals(List.of(READER_ROLE), rule.getRole());

		rule.setId("TestSecurityCoverage_coveredCopy");
		_editor.putRoleRule(rule);

		assertEquals(List.of("TestSecurityCoverage_coveredCopy"), roleRuleIds());
		assertEquals(1, _editor.storedRuleCount());
		assertNull("An unknown rule has no editable copy.", _editor.editableRoleRule("noSuchRule"));

		assertTrue(_editor.removeRoleRule("TestSecurityCoverage_coveredCopy"));
		assertEquals(Collections.emptyList(), roleRuleIds());
	}

	public void testAccessRightsRoundTrip() throws Exception {
		TLClass orphan = type(ORPHAN);
		TLClassAccessRights entry = _editor.editableAccessRights(orphan);
		assertEquals(ORPHAN, entry.getName());
		assertFalse("A fresh entry has no flags set.", entry.isInternal());
		assertEquals(Collections.emptyList(), entry.getGrants());

		entry.getGrants().add(newGrant(SimpleBoundCommandGroup.READ_NAME, READER_ROLE));
		_editor.putAccessRights(entry);

		TLClassAccessRights stored = _editor.editableAccessRights(orphan);
		assertEquals(1, stored.getGrants().size());
		AccessRule grant = stored.getGrants().get(0);
		assertEquals(SimpleBoundCommandGroup.READ_NAME, grant.getOperation().id());
		assertEquals(List.of(READER_ROLE), grant.getRoles().stream().map(RoleConfig::getName).toList());
		assertEquals(1, _editor.storedAccessRightsCount());

		_editor.setInternal(orphan, true);
		stored = _editor.editableAccessRights(orphan);
		assertTrue("The flag is stored on the entry of the type.", stored.isInternal());
		assertEquals("Storing the flag keeps the grants of the entry.", 1, stored.getGrants().size());

		_editor.setWithoutSecurity(orphan, true);
		stored = _editor.editableAccessRights(orphan);
		assertTrue(stored.isWithoutSecurity());
		assertFalse("Excluding the type from access control drops the internal mark, the two contradicting each other.",
			stored.isInternal());
		assertEquals("The entry is replaced by name, not appended.", 1, _editor.storedAccessRightsCount());

		_editor.setInternal(orphan, true);
		stored = _editor.editableAccessRights(orphan);
		assertTrue(stored.isInternal());
		assertFalse("Marking the type internal drops the exclusion from access control.", stored.isWithoutSecurity());
		assertEquals("Storing the marks keeps the grants of the entry.", 1, stored.getGrants().size());

		ModelAccessRights onlyEntry = _editor.storedAccessRights().get(0);
		assertEquals(ORPHAN, onlyEntry.getName());
	}

	/**
	 * The operations declared for a type are stored with the entry, and the declarations of the
	 * base configuration stay in effect beside the stored ones.
	 */
	public void testOperationDeclarationsRoundTrip() throws Exception {
		TLClass type = type(WITH_OPERATIONS);
		TLClassAccessRights entry = _editor.editableAccessRights(type);
		assertEquals("The declarations of the base configuration are shown.",
			List.of(SimpleBoundCommandGroup.FINISH_NAME), operationNames(entry));
		entry.getOperations().add(newOperation(SHOW_OPERATION, SimpleBoundCommandGroup.WRITE_NAME));
		entry.getGrants().add(newGrant(SHOW_OPERATION, READER_ROLE));
		_editor.putAccessRights(entry);

		TLClassAccessRights stored = _editor.editableAccessRights(type);
		assertEquals(List.of(SimpleBoundCommandGroup.FINISH_NAME, SHOW_OPERATION), operationNames(stored));
		OperationDeclaration operation = stored.getOperations().get(1);
		assertEquals(SimpleBoundCommandGroup.WRITE_NAME, operation.getImpliedBy().id());
		assertEquals("Storing the declarations keeps the grants of the entry.", 1, stored.getGrants().size());

		_editor.setInternal(type, true);
		assertEquals("Storing a mark keeps the declarations of the entry.", 2,
			_editor.editableAccessRights(type).getOperations().size());

		TLClassAccessRights effective =
			(TLClassAccessRights) grantsConfig(effectiveGrants()).getSecurityConfig().get(WITH_OPERATIONS);
		assertEquals("The declarations of the base configuration and the stored ones are in effect.",
			List.of(SimpleBoundCommandGroup.FINISH_NAME, SHOW_OPERATION), operationNames(effective));
		assertEquals("The grant of the base configuration stays in effect before the stored one.",
			List.of(SimpleBoundCommandGroup.READ_NAME, SHOW_OPERATION),
			effective.getGrants().stream().map(grant -> grant.getOperation().id()).toList());
	}

	private static List<String> operationNames(TLClassAccessRights entry) {
		return entry.getOperations().stream().map(o -> o.getName().id()).toList();
	}

	public void testEditShowsTheMarkOfTheBaseConfiguration() throws Exception {
		TLModule module = type(IN_INTERNAL_MODULE).getModule();
		TLModuleAccessRights entry = _editor.editableAccessRights(module);
		assertTrue("The mark of the underlying configuration is in effect, though not stored.", entry.isInternal());
		assertFalse(entry.isWithoutSecurity());

		assertTrue(_editor.editableAccessRights(type(INTERNAL)).isInternal());
	}

	public void testEditDoesNotSetDefaults() throws Exception {
		TLClassAccessRights entry = _editor.editableAccessRights(type(ORPHAN));
		assertFalse("A value in effect by default is not set explicitly.",
			entry.valueSet(entry.descriptor().getProperty(TypeBasedAccessRights.INTERNAL)));
		assertFalse(entry.valueSet(entry.descriptor().getProperty(TLClassAccessRights.ACCESS_PARENT)));
		assertFalse(entry.valueSet(entry.descriptor().getProperty(TLClassAccessRights.DISCOVER_ATTRIBUTES)));
	}

	public void testEditShowsTheDiscoverAttributesOfTheBaseConfiguration() throws Exception {
		TLClassAccessRights entry = _editor.editableAccessRights(type(MODULE + ":Named"));
		assertEquals("The discover attributes of the underlying configuration are in effect, though not stored.",
			List.of("name"), entry.getDiscoverAttributes());
	}

	public void testDroppedMarkOverridesTheBaseConfiguration() throws Exception {
		TLModule module = type(IN_INTERNAL_MODULE).getModule();
		TLModuleAccessRights entry = _editor.editableAccessRights(module);
		entry.setInternal(false);
		_editor.putAccessRights(entry);

		assertFalse("The stored value takes precedence over the one in effect.",
			_editor.editableAccessRights(module).isInternal());

		String base = BASE_GRANTS.formatted(INTERNAL_MODULE);
		ModelAccessRights merged = grantsConfig(overlay(base, _editor.getGrantsFile())).getSecurityConfig()
			.get(INTERNAL_MODULE);
		assertFalse("The stored entry drops the mark of the underlying layers.",
			((TLModuleAccessRights) merged).isInternal());
	}

	public void testAccessParentRoundTrip() throws Exception {
		TLClass contained = type(SINGLE_CONTAINED);
		TLClassAccessRights entry = _editor.editableAccessRights(contained);
		entry.getGrants().add(newGrant(SimpleBoundCommandGroup.READ_NAME, READER_ROLE));
		entry.setInternal(true);
		_editor.putAccessRights(entry);

		_editor.setAccessParent(contained, container(CONTAINER_REFERENCE));
		TLClassAccessRights stored = _editor.editableAccessRights(contained);
		assertEquals(CONTAINER_REFERENCE,
			((ContainerAccessParent.Config) stored.getAccessParent().getDefinition()).getReference().qualifiedName());
		assertEquals("A type with an access parent has no grants of its own.", 0, stored.getGrants().size());
		assertFalse("A type with an access parent has no marks of its own.", stored.isInternal());

		_editor.setInternal(contained, true);
		stored = _editor.editableAccessRights(contained);
		assertNull("Marking the type internal drops its access parent.", stored.getAccessParent());

		_editor.setAccessParent(contained, container(CONTAINER_REFERENCE));
		_editor.setAccessParent(contained, null);
		assertNull(_editor.editableAccessRights(contained).getAccessParent());
	}

	/**
	 * The label of the given operation as the user knows it.
	 */
	private static String operationLabel(Resources resources, String operation) {
		return resources
			.getString(com.top_logic.tool.boundsec.simple.I18NConstants.COMMAND_GROUP_NAMES.key(operation));
	}

	/**
	 * A type delegating only Read grants the other operations itself, but must not grant Read.
	 */
	public void testGrantBesideRestrictedParentIsStored() throws Exception {
		TLClass restricted = type(RESTRICTED_LINKED);
		TLClassAccessRights entry = _editor.editableAccessRights(restricted);
		assertTrue("The restriction of the underlying configuration is shown.",
			AccessParentConfig.isRestricted(entry.getAccessParent()));
		entry.getGrants().add(newGrant(SimpleBoundCommandGroup.WRITE_NAME, READER_ROLE));
		_editor.putAccessRights(entry);

		TLClassAccessRights stored = _editor.editableAccessRights(restricted);
		assertEquals(1, stored.getGrants().size());
		assertEquals("A grant of an operation not delegated is fine.", List.of(), constraintFailures(stored));

		stored.getGrants().add(newGrant(SimpleBoundCommandGroup.READ_NAME, READER_ROLE));
		_editor.putAccessRights(stored);
		List<ConstraintFailure> failures = constraintFailures(_editor.editableAccessRights(restricted));
		assertEquals("A grant of a delegated operation is a problem: " + failures, 1, failures.size());
		Resources resources = Resources.getInstance();
		String message = resources.getString(failures.get(0).getConstraintName());
		String grantsLabel =
			resources.getString(stored.descriptor().getProperty(TLClassAccessRights.GRANTS).labelKey(null));
		assertTrue("The problem names the grants: " + message, message.contains(grantsLabel));
		String readLabel = operationLabel(resources, SimpleBoundCommandGroup.READ_NAME);
		String writeLabel = operationLabel(resources, SimpleBoundCommandGroup.WRITE_NAME);
		assertTrue("The problem names the delegated operation granted by its label: " + message,
			message.contains(readLabel));
		assertFalse("The operation not delegated is fine: " + message, message.contains(writeLabel));
	}

	/**
	 * Setting an access parent restricted to Read keeps the grants of the operations it does not
	 * delegate.
	 */
	public void testRestrictedAccessParentKeepsUndelegatedGrants() throws Exception {
		TLClass contained = type(SINGLE_CONTAINED);
		TLClassAccessRights entry = _editor.editableAccessRights(contained);
		entry.getGrants().add(newGrant(SimpleBoundCommandGroup.READ_NAME, READER_ROLE));
		entry.getGrants().add(newGrant(SimpleBoundCommandGroup.WRITE_NAME, READER_ROLE));
		entry.getGrants().add(newGrant(SimpleBoundCommandGroup.DISCOVER_NAME, READER_ROLE));
		entry.setInternal(true);
		_editor.putAccessRights(entry);

		ContainerAccessParent.Config definition =
			(ContainerAccessParent.Config) container(CONTAINER_REFERENCE);
		definition.setOperations(List.of(new CommandGroupReference(SimpleBoundCommandGroup.READ_NAME)));
		_editor.setAccessParent(contained, definition);

		TLClassAccessRights stored = _editor.editableAccessRights(contained);
		assertTrue(AccessParentConfig.isRestricted(stored.getAccessParent()));
		assertEquals("The grants of the delegated operations, Discover among them, are dropped.",
			List.of(SimpleBoundCommandGroup.WRITE_NAME),
			stored.getGrants().stream().map(grant -> grant.getOperation().id()).toList());
		assertFalse("A type with an access parent has no marks of its own.", stored.isInternal());
		assertEquals(List.of(), constraintFailures(stored));
	}

	/**
	 * An access parent with several candidates is stored with all of them; the grants of the
	 * operations no candidate delegates are kept, a grant of an operation a candidate delegates is a
	 * problem.
	 */
	public void testAnyOfStored() throws Exception {
		TLClass contained = type(SINGLE_CONTAINED);
		TLClassAccessRights entry = _editor.editableAccessRights(contained);
		entry.getGrants().add(newGrant(SimpleBoundCommandGroup.READ_NAME, READER_ROLE));
		entry.getGrants().add(newGrant(SimpleBoundCommandGroup.WRITE_NAME, READER_ROLE));
		entry.getGrants().add(newGrant(SimpleBoundCommandGroup.DELETE_NAME, READER_ROLE));
		_editor.putAccessRights(entry);

		ContainerAccessParent.Config writeByContainer = (ContainerAccessParent.Config) container(CONTAINER_REFERENCE);
		writeByContainer.setOperations(List.of(new CommandGroupReference(SimpleBoundCommandGroup.WRITE_NAME)));
		RefererAccessParent.Config readByReferer = TypedConfiguration.newConfigItem(RefererAccessParent.Config.class);
		readByReferer.setReference(TLModelPartRef.ref(CONTAINER_REFERENCE));
		readByReferer.setOperations(List.of(new CommandGroupReference(SimpleBoundCommandGroup.READ_NAME)));
		AnyOfAccessParent.Config anyOf = TypedConfiguration.newConfigItem(AnyOfAccessParent.Config.class);
		anyOf.getCandidates().add(writeByContainer);
		anyOf.getCandidates().add(readByReferer);
		_editor.setAccessParent(contained, anyOf);

		TLClassAccessRights stored = _editor.editableAccessRights(contained);
		AnyOfAccessParent.Config storedAnyOf = (AnyOfAccessParent.Config) stored.getAccessParent().getDefinition();
		assertEquals(2, storedAnyOf.getCandidates().size());
		assertTrue(storedAnyOf.getCandidates().get(0) instanceof ContainerAccessParent.Config);
		RefererAccessParent.Config storedReferer = (RefererAccessParent.Config) storedAnyOf.getCandidates().get(1);
		assertEquals(CONTAINER_REFERENCE, storedReferer.getReference().qualifiedName());
		assertEquals("The grants of the operations a candidate delegates are dropped.",
			List.of(SimpleBoundCommandGroup.DELETE_NAME),
			stored.getGrants().stream().map(grant -> grant.getOperation().id()).toList());
		assertEquals(List.of(), constraintFailures(stored));

		stored.getGrants().add(newGrant(SimpleBoundCommandGroup.READ_NAME, READER_ROLE));
		_editor.putAccessRights(stored);
		assertEquals("Read is delegated by a candidate.", 1,
			constraintFailures(_editor.editableAccessRights(contained)).size());
	}

	/**
	 * An access parent without a candidate leading to the container leaves Create to the grants of
	 * the type.
	 */
	public void testAnyOfWithoutContainerKeepsCreateGrant() throws Exception {
		TLClass contained = type(SINGLE_CONTAINED);
		TLClassAccessRights entry = _editor.editableAccessRights(contained);
		entry.getGrants().add(newGrant(SimpleBoundCommandGroup.CREATE_NAME, READER_ROLE));
		entry.getGrants().add(newGrant(SimpleBoundCommandGroup.WRITE_NAME, READER_ROLE));
		_editor.putAccessRights(entry);

		AnyOfAccessParent.Config anyOf = TypedConfiguration.newConfigItem(AnyOfAccessParent.Config.class);
		anyOf.getCandidates().add(referer(CONTAINER_REFERENCE));
		anyOf.getCandidates().add(referer(CONTAINER_REFERENCE));
		_editor.setAccessParent(contained, anyOf);

		TLClassAccessRights stored = _editor.editableAccessRights(contained);
		assertEquals("Create is not delegated.", List.of(SimpleBoundCommandGroup.CREATE_NAME),
			stored.getGrants().stream().map(grant -> grant.getOperation().id()).toList());
		assertEquals(List.of(), constraintFailures(stored));

		stored.getGrants().add(newGrant(SimpleBoundCommandGroup.WRITE_NAME, READER_ROLE));
		_editor.putAccessRights(stored);
		assertEquals("Write is delegated.", 1, constraintFailures(_editor.editableAccessRights(contained)).size());
	}

	/**
	 * An access parent naming the object itself as candidate keeps all grants of the type, which
	 * decide beside the access parent.
	 */
	public void testSelfCandidateKeepsGrants() throws Exception {
		TLClass contained = type(SINGLE_CONTAINED);
		TLClassAccessRights entry = _editor.editableAccessRights(contained);
		entry.getGrants().add(newGrant(SimpleBoundCommandGroup.READ_NAME, READER_ROLE));
		entry.getGrants().add(newGrant(SimpleBoundCommandGroup.WRITE_NAME, READER_ROLE));
		_editor.putAccessRights(entry);

		AnyOfAccessParent.Config anyOf = TypedConfiguration.newConfigItem(AnyOfAccessParent.Config.class);
		anyOf.getCandidates().add(self());
		anyOf.getCandidates().add(container(CONTAINER_REFERENCE));
		_editor.setAccessParent(contained, anyOf);

		TLClassAccessRights stored = _editor.editableAccessRights(contained);
		assertEquals("The grants decide beside the container.",
			List.of(SimpleBoundCommandGroup.READ_NAME, SimpleBoundCommandGroup.WRITE_NAME),
			stored.getGrants().stream().map(grant -> grant.getOperation().id()).toList());
		assertEquals(List.of(), constraintFailures(stored));
	}

	private static RefererAccessParent.Config referer(String reference) {
		RefererAccessParent.Config result = TypedConfiguration.newConfigItem(RefererAccessParent.Config.class);
		result.setReference(TLModelPartRef.ref(reference));
		return result;
	}

	private static List<ConstraintFailure> constraintFailures(TLClassAccessRights entry) throws Exception {
		ConstraintChecker checker = new ConstraintChecker();
		checker.check(entry);
		return checker.getFailures();
	}

	public void testMarkDropsAnInheritedAccessParent() throws Exception {
		TLClass part = type(EXPLICIT_PART);
		assertNotNull("The access parent of the underlying configuration is shown.",
			_editor.editableAccessRights(part).getAccessParent());

		_editor.setInternal(part, true);

		TLClassAccessRights stored = _editor.editableAccessRights(part);
		assertTrue(stored.isInternal());
		assertTrue("Not writing the access parent would leave the one of the underlying layers in effect.",
			stored.getAccessParent().getDefinition() instanceof SelfAccessParent.Config);

		String base = BASE_ACCESS_PARENT.formatted(EXPLICIT_PART, EXPLICIT_PART_REFERENCE);
		TLClassAccessRights merged = (TLClassAccessRights) grantsConfig(overlay(base, _editor.getGrantsFile()))
			.getSecurityConfig().get(EXPLICIT_PART);
		assertTrue(merged.isInternal());
		assertFalse("The stored entry overrides the access parent of the underlying layers.",
			AccessParentConfig.delegates(merged.getAccessParent()));
	}

	public void testRemovingAnInheritedAccessParentStoresSelf() throws Exception {
		TLClass part = type(EXPLICIT_PART);
		TLClassAccessRights entry = _editor.editableAccessRights(part);
		entry.setAccessParent(null);
		_editor.putAccessRights(entry);

		assertTrue(_editor.editableAccessRights(part).getAccessParent().getDefinition() instanceof SelfAccessParent.Config);
	}

	public void testRemovingAStoredAccessParentStoresNothing() throws Exception {
		TLClass contained = type(SINGLE_CONTAINED);
		_editor.setAccessParent(contained, container(CONTAINER_REFERENCE));
		TLClassAccessRights entry = _editor.editableAccessRights(contained);
		entry.setAccessParent(null);
		_editor.putAccessRights(entry);

		assertNull("The underlying layers set none, so dropping the stored one suffices.",
			_editor.editableAccessRights(contained).getAccessParent());
	}

	public void testSelfKeepsOwnDefinition() throws Exception {
		TLClass contained = type(SINGLE_CONTAINED);
		TLClassAccessRights entry = _editor.editableAccessRights(contained);
		entry.getGrants().add(newGrant(SimpleBoundCommandGroup.READ_NAME, READER_ROLE));
		_editor.putAccessRights(entry);

		_editor.setAccessParent(contained, self());
		TLClassAccessRights stored = _editor.editableAccessRights(contained);
		assertTrue(stored.getAccessParent().getDefinition() instanceof SelfAccessParent.Config);
		assertEquals("A type deciding for itself keeps its grants.", 1, stored.getGrants().size());
	}

	/**
	 * The written file is layered onto a base configuration in the same way as an application
	 * layers its configuration onto the one of the framework.
	 */
	public void testLayerOntoBaseConfiguration() throws Exception {
		_editor.putRoleParentRule(newParentRule());

		ElementAccessManager.Config merged = accessManagerConfig(overlay(BASE_CONFIG, _editor.getAccessManagerFile()));
		assertEquals("The implementation class of the base configuration stays in effect.",
			ACCESS_MANAGER_CLASS, merged.getImplementationClass().getName());
		assertEquals("The rules of both configuration layers are kept.",
			List.of(BASE_PARENT_ID, PARENT_RULE_ID),
			merged.getSecurityParents().getRules().stream().map(NavigationRuleConfig::getId).toList());
	}

	/**
	 * An edited rule of the base configuration replaces the base rule when the written file is
	 * layered onto the base configuration: its path is not appended to the one of the base rule.
	 */
	public void testEditedBaseRuleReplacesTheBaseRule() throws Exception {
		NavigationRuleConfig rule = _editor.editableRoleParentRule(BASE_PARENT_ID);
		_editor.putRoleParentRule(rule);

		ElementAccessManager.Config merged = accessManagerConfig(overlay(BASE_CONFIG, _editor.getAccessManagerFile()));
		List<NavigationRuleConfig> rules = merged.getSecurityParents().getRules();
		assertEquals(List.of(BASE_PARENT_ID), rules.stream().map(NavigationRuleConfig::getId).toList());
		assertEquals("The path of the stored rule replaces the path of the base rule.",
			1, rules.get(0).getPathElements().size());
	}

	/**
	 * A file the service editor stored as overlay onto the base configuration - an updated rule of
	 * the base configuration with a single changed property, an added rule and a removed rule of the
	 * base configuration - is read by the security definition editor: the changed and the added
	 * rule are stored rules, complete as they are in effect, the removed rule is a removed rule, and
	 * the unchanged rules of the base configuration are not stored.
	 */
	public void testReadsTheOverlayOfTheServiceEditor() throws Exception {
		ElementAccessManager.Config config =
			TypedConfiguration.copy(accessManagerConfig(InAppServiceConfigStore.readBase(_editor.getAccessManagerFile())));
		findRule(config.getSecurityParents().getRules(), BASE_PARENT_ID).setInherit(false);
		config.getSecurityParents().getRules().add(newParentRule());
		config.getRoleRules().getRules().remove(findRule(config.getRoleRules().getRules(), BASE_ROLE_RULE_ID));
		InAppServiceConfigStore.store(_editor.getAccessManagerFile(), AccessManager.class, config);
		String written = FileUtilities.readFileToString(_editor.getAccessManagerFile());
		assertTrue("Only the changed property of the base rule is written: " + written,
			written.contains("operation=\"update\"") && !written.contains(CHILD_OF_COVERED));

		assertEquals(List.of(BASE_PARENT_ID, PARENT_RULE_ID), parentIds());
		NavigationRuleConfig changed = _editor.storedRoleParentRules().get(0);
		assertFalse(changed.isInherit());
		assertEquals("The changed rule is complete.", CHILD_OF_COVERED, changed.getMetaElement());
		assertEquals(1, changed.getPathElements().size());
		assertEquals(Set.of(BASE_ROLE_RULE_ID), _editor.removedRoleRules());
		assertEquals(Collections.emptySet(), _editor.removedRoleParentRules());
		assertEquals("Unchanged rules of the base configuration are not stored.", Collections.emptyList(),
			roleRuleIds());
		assertEquals(2, _editor.storedRuleCount());
	}

	/**
	 * What the security definition editor stores is the configuration the service editor reads, in
	 * the format the service editor writes.
	 */
	public void testStoresTheOverlayOfTheServiceEditor() throws Exception {
		NavigationRuleConfig edited = _editor.editableRoleParentRule(BASE_PARENT_ID);
		edited.setInherit(false);
		_editor.putRoleParentRule(edited);
		_editor.putRoleParentRule(newParentRule());
		_editor.removeRoleRule(BASE_ROLE_RULE_ID);

		File file = _editor.getAccessManagerFile();
		String written = FileUtilities.readFileToString(file);
		assertFalse("No rule replaces the one of the base configuration: " + written,
			written.contains("override"));

		ElementAccessManager.Config effective = accessManagerConfig(
			InAppServiceConfigStore.readOnto(InAppServiceConfigStore.readBase(file), file));
		List<NavigationRuleConfig> parents = effective.getSecurityParents().getRules();
		assertFalse(findRule(parents, BASE_PARENT_ID).isInherit());
		assertEquals(1, findRule(parents, BASE_PARENT_ID).getPathElements().size());
		assertNotNull(findRule(parents, PARENT_RULE_ID));
		assertNull(findRule(effective.getRoleRules().getRules(), BASE_ROLE_RULE_ID));

		InAppServiceConfigStore.store(file, AccessManager.class, effective);
		assertEquals("The service editor stores the same file.", written, FileUtilities.readFileToString(file));
	}

	/**
	 * A rule a later version of the base configuration adds is in effect also after the security
	 * definition editor stored its rules, and is no stored rule.
	 */
	public void testLaterBaseRuleStaysInEffect() throws Exception {
		_editor.putRoleParentRule(newParentRule());

		File autoconf = BasicTestCase.createNamedTestFile("autoconf");
		FileUtilities.deleteR(autoconf);
		FileUtilities.enforceDirectory(autoconf);
		String formerAutoconf = System.getProperty(XMLProperties.Setting.AUTO_CONF);
		System.setProperty(XMLProperties.Setting.AUTO_CONF, autoconf.getAbsolutePath());
		try {
			FileUtilities.writeStringToFile(LATER_BASE_CONFIG,
				new File(autoconf, "later-base" + InAppServiceConfigStore.FILE_SUFFIX), StringServices.UTF8);
			TLServiceUtils.reloadConfigurations();

			assertTrue("A rule the base configuration adds is in effect.",
				effectiveParentIds().contains(LATER_BASE_PARENT_ID));
			assertFalse(_editor.isStoredRoleParentRule(LATER_BASE_PARENT_ID));

			_editor.removeRoleParentRule(PARENT_RULE_ID);
			_editor.putRoleParentRule(newParentRule());
			assertTrue("Storing again keeps the rule the base configuration adds.",
				effectiveParentIds().contains(LATER_BASE_PARENT_ID));
			assertFalse(_editor.isStoredRoleParentRule(LATER_BASE_PARENT_ID));
			assertEquals(List.of(PARENT_RULE_ID), parentIds());
		} finally {
			if (formerAutoconf == null) {
				System.clearProperty(XMLProperties.Setting.AUTO_CONF);
			} else {
				System.setProperty(XMLProperties.Setting.AUTO_CONF, formerAutoconf);
			}
			TLServiceUtils.reloadConfigurations();
			FileUtilities.deleteR(autoconf);
		}
	}

	private List<String> effectiveParentIds() throws Exception {
		File file = _editor.getAccessManagerFile();
		return accessManagerConfig(InAppServiceConfigStore.readOnto(InAppServiceConfigStore.readBase(file), file))
			.getSecurityParents().getRules().stream().map(NavigationRuleConfig::getId).toList();
	}

	private static <R extends NavigationRuleConfig> R findRule(List<R> rules, String id) {
		for (R rule : rules) {
			if (rule.getId().equals(id)) {
				return rule;
			}
		}
		return null;
	}

	private ApplicationConfig.Config effectiveGrants() throws Exception {
		File file = _editor.getGrantsFile();
		return InAppServiceConfigStore.readOnto(InAppServiceConfigStore.readBase(file), file);
	}

	/**
	 * A role parent rule for {@link #SINGLE_CONTAINED} navigating {@link #CONTAINER_REFERENCE}
	 * backwards.
	 */
	private static NavigationRuleConfig newParentRule() {
		NavigationRuleConfig rule = TypedConfiguration.newConfigItem(NavigationRuleConfig.class);
		rule.setId(PARENT_RULE_ID);
		rule.setMetaElement(SINGLE_CONTAINED);
		rule.setInherit(true);
		PathElementConfig step = TypedConfiguration.newConfigItem(PathElementConfig.class);
		step.setAttribute(TLModelPartRef.ref(CONTAINER_REFERENCE));
		step.setInverse(true);
		rule.getPathElements().add(step);
		return rule;
	}

	private List<String> parentIds() throws Exception {
		return _editor.storedRoleParentRules().stream().map(NavigationRuleConfig::getId).toList();
	}

	private List<String> roleRuleIds() throws Exception {
		return _editor.storedRoleRules().stream().map(NavigationRuleConfig::getId).toList();
	}

	private static AccessGrant newGrant(String operation, String role) {
		AccessGrant result = TypedConfiguration.newConfigItem(AccessGrant.class);
		result.update(result.descriptor().getProperty(AccessRule.OPERATION), new CommandGroupReference(operation));
		RoleConfig roleConfig = TypedConfiguration.newConfigItem(RoleConfig.class);
		roleConfig.setName(role);
		result.getRoles().add(roleConfig);
		return result;
	}

	private static OperationDeclaration newOperation(String operation, String impliedBy) {
		OperationDeclaration result = TypedConfiguration.newConfigItem(OperationDeclaration.class);
		result.setName(new CommandGroupReference(operation));
		result.setImpliedBy(new CommandGroupReference(impliedBy));
		return result;
	}

	private static TLClass type(String qualifiedTypeName) {
		return (TLClass) TLModelUtil.findType(qualifiedTypeName);
	}

	/**
	 * Reads the given file on top of the given base configuration, in the same way as an
	 * application layers its configuration onto the one of the framework.
	 */
	private static ApplicationConfig.Config overlay(String base, File increment) throws Exception {
		Protocol log = new BufferingProtocol();
		ApplicationConfig.Config baseConfig = (ApplicationConfig.Config) newAppConfigReader(log)
			.setSource(CharacterContents.newContent(base))
			.read();
		if (!increment.exists()) {
			// Nothing is stored.
			return baseConfig;
		}
		ApplicationConfig.Config result = (ApplicationConfig.Config) newAppConfigReader(log)
			.setBaseConfig(baseConfig)
			.setSource(BinaryDataFactory.createBinaryData(increment))
			.read();
		log.checkErrors();
		return result;
	}

	private static ConfigurationReader newAppConfigReader(Protocol log) {
		Map<String, ConfigurationDescriptor> descriptors =
			Collections.singletonMap(InAppServiceConfigStore.APPLICATION_TAG,
				TypedConfiguration.getConfigurationDescriptor(ApplicationConfig.Config.class));
		return new ConfigurationReader(new DefaultInstantiationContext(log), descriptors);
	}

	private static SecurityConfigurationService.Config grantsConfig(ApplicationConfig.Config config) {
		ModuleConfiguration entry = config.getServices().get(SecurityConfigurationService.class);
		assertNotNull("The access rights are configured.", entry);
		return (SecurityConfigurationService.Config) entry.getInstance();
	}

	private static ElementAccessManager.Config accessManagerConfig(ApplicationConfig.Config config) {
		ModuleConfiguration entry = config.getServices().get(AccessManager.class);
		assertNotNull("The access manager is configured.", entry);
		return (ElementAccessManager.Config) entry.getInstance();
	}

	private static PolymorphicConfiguration<? extends AccessParentDefinition> container(String composition) {
		ContainerAccessParent.Config config = TypedConfiguration.newConfigItem(ContainerAccessParent.Config.class);
		config.setReference(TLModelPartRef.ref(composition));
		return config;
	}

	private static PolymorphicConfiguration<? extends AccessParentDefinition> self() {
		return TypedConfiguration.newConfigItem(SelfAccessParent.Config.class);
	}

	/** Return the suite of tests to perform. */
	public static Test suite() {
		Test suite = ServiceTestSetup.createSetup(new TestSuite(TestSecurityDefinitionEditor.class),
			SecurityCoverageCheck.Module.INSTANCE);
		return ElementWebTestSetup.createElementWebTestSetup(suite);
	}

}
