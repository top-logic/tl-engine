/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.boundsec.manager.coverage;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.element.util.ElementWebTestSetup;

import com.top_logic.element.boundsec.manager.coverage.CoverageFinding;
import com.top_logic.element.boundsec.manager.coverage.CoverageStatus;
import com.top_logic.element.boundsec.manager.coverage.FindingKind;
import com.top_logic.element.boundsec.manager.coverage.I18NConstants;
import com.top_logic.element.boundsec.manager.coverage.SecurityCoverageAnalysis;
import com.top_logic.element.boundsec.manager.coverage.TypeCoverage;
import com.top_logic.element.boundsec.manager.rule.NavigationRule;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModelPart;
import com.top_logic.model.security.AccessParentFunction;
import com.top_logic.model.security.AnyOfRelation;
import com.top_logic.model.security.ContainerRelation;
import com.top_logic.model.security.TargetRelation;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.util.Resources;

/**
 * Test for the {@link SecurityCoverageAnalysis} against the model module
 * {@code TestSecurityCoverage} of the element test application.
 *
 * <p>
 * The module declares one type per case the analysis must distinguish; the role rules, the role
 * parent rules, the access parents and the grants are declared in {@code element.test.config.xml}.
 * </p>
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
@SuppressWarnings("javadoc")
public class TestSecurityCoverageAnalysis extends BasicTestCase {

	/** Name of the analyzed test model module. */
	private static final String MODULE = "TestSecurityCoverage";

	/** Name of the module that is kept out of the analysis. */
	private static final String EXCLUDED_MODULE = "TestSecurityCoverageExcluded";

	/** Part delegating to its container, with a grant of its module only. */
	private static final String MODULE_PART = "TestSecurityCoverageModuleGrant:ModulePart";

	/** Part delegating to its container, with a grant of its own besides the grant of its module. */
	private static final String OWN_GRANT_PART = "TestSecurityCoverageModuleGrant:OwnGrantPart";

	/** Type with a role rule and a read grant. */
	private static final String COVERED = MODULE + ":Covered";

	/** Specialization inheriting the role rule and the grant of {@link #COVERED}. */
	private static final String COVERED_SUB = MODULE + ":CoveredSub";

	/** Type whose role source is a role parent rule pointing to {@link #COVERED}. */
	private static final String CHILD_OF_COVERED = MODULE + ":ChildOfCovered";

	/**
	 * Type whose role source is a role parent rule ending at an abstract type, whose concrete
	 * specialization has the security root as role parent.
	 */
	private static final String CHILD_OF_ABSTRACT = MODULE + ":ChildOfAbstract";

	/** Type with a role rule and only an attribute grant. */
	private static final String PART_ONLY = MODULE + ":PartOnly";

	/** Type without a role source and without a container. */
	private static final String ORPHAN = MODULE + ":Orphan";

	/** Type contained in exactly one composition. */
	private static final String SINGLE_CONTAINED = MODULE + ":SingleContained";

	/** Type contained in two compositions. */
	private static final String DOUBLE_CONTAINED = MODULE + ":DoubleContained";

	/** Composition part of {@link #COVERED} without any definition. */
	private static final String PART_OF_COVERED = MODULE + ":PartOfCovered";

	/** Composition part of {@link #PART_OF_COVERED}. */
	private static final String SUB_PART = MODULE + ":SubPart";

	/** Type with a configured access parent navigating a composition backwards, and a shadowed rule. */
	private static final String EXPLICIT_PART = MODULE + ":ExplicitPart";

	/** Type with a configured access parent navigating its own reference forwards. */
	private static final String LINKED = MODULE + ":Linked";

	/**
	 * Type delegating Read and the declared operation TestCoverageShow to its access parent,
	 * declaring Finish as well, without grants of its own.
	 */
	private static final String RESTRICTED_LINKED = MODULE + ":RestrictedLinked";

	/** Type delegating Write to its access parent, without grants of its own. */
	private static final String RESTRICTED_WRITE = MODULE + ":RestrictedWrite";

	/** Composition containing {@link #EXPLICIT_PART}. */
	private static final String EXPLICIT_PARTS_REFERENCE = MODULE + ":Covered#explicitParts";

	/** Reference of {@link #LINKED} leading to its access parent. */
	private static final String TARGET_REFERENCE = MODULE + ":Linked#target";

	/** The role rule shadowed by the access parent of {@link #EXPLICIT_PART}. */
	private static final String SHADOWED_RULE_ID = "TestSecurityCoverage_explicitPart";

	/** Composition part configured to delegate to whichever container holds it. */
	private static final String ANY_CONTAINER_PART = MODULE + ":AnyContainerPart";

	/** Id of the role rule the configured container of {@link #ANY_CONTAINER_PART} shadows. */
	private static final String ANY_CONTAINER_RULE_ID = "TestSecurityCoverage_anyContainerPart";

	/** Composition part configured to decide for itself. */
	private static final String SELF_DECIDING = MODULE + ":SelfDeciding";

	/** Specialization of {@link #LINKED} configured to decide for itself. */
	private static final String LINKED_SUB = MODULE + ":LinkedSub";

	/** Owner and part of the same to-one composition. */
	private static final String RECURSIVE = MODULE + ":Recursive";

	/** The to-one composition of {@link #RECURSIVE} holding objects of its own type. */
	private static final String DETAIL_REFERENCE = MODULE + ":Recursive#detail";

	/** Type delegating to its folder or, for Read, to the documents relating it. */
	private static final String ANY_OF_PART = "TestAccessParentAnyOf:Part";

	/** Type with a read grant to a role that no rule delivers on it. */
	private static final String DEAD_GRANT = MODULE + ":DeadGrant";

	/** Type in no composition, granting Create to {@link #ROLE_ROOT_CREATOR}. */
	private static final String CREATED_AT_ROOT = MODULE + ":CreatedAtRoot";

	/** Type in no composition, granting Create to {@link #ROLE_SELF_CREATOR}. */
	private static final String CREATED_BY_SELF = MODULE + ":CreatedBySelf";

	/** Type granting Read to {@link #ROLE_ROOT_CREATOR}. */
	private static final String READ_AT_ROOT = MODULE + ":ReadAtRoot";

	/** Type in a composition, granting Create to {@link #ROLE_CONTAINER_CREATOR}. */
	private static final String CREATED_IN_CONTAINER = MODULE + ":CreatedInContainer";

	/** Type in a composition, granting Create to {@link #ROLE_ROOT_CREATOR}. */
	private static final String CREATED_IN_CONTAINER_AT_ROOT = MODULE + ":CreatedInContainerAtRoot";

	/** Type in no composition referencing the container type, granting Create to {@link #ROLE_CONTAINER_CREATOR}. */
	private static final String CREATED_AT_REFERENCED = MODULE + ":CreatedAtReferenced";

	/**
	 * Type in no composition referenced by the container type with an inverse reference, granting
	 * Create to {@link #ROLE_CONTAINER_CREATOR}.
	 */
	private static final String CREATED_AT_INVERSE = MODULE + ":CreatedAtInverse";

	/** The type of the security root of the test application. */
	private static final String ROOT_TYPE = "SecurityStructure:Root";

	/**
	 * Type held in the composition to its generalization, granting Create to
	 * {@link #ROLE_CONTAINER_CREATOR}.
	 */
	private static final String CREATED_SPECIAL = MODULE + ":CreatedSpecial";

	/** Type held by the composition as {@link #CONTAINER_A} narrows it down. */
	private static final String ITEM_A = MODULE + ":ItemA";

	/** Type held by the composition as {@link #CONTAINER_B} narrows it down. */
	private static final String ITEM_B = MODULE + ":ItemB";

	/** Container of {@link #ITEM_B}. */
	private static final String CONTAINER_B = MODULE + ":ContainerB";

	/** Container of {@link #ITEM_A}, delivering {@link #ROLE_ITEM_CREATOR}. */
	private static final String CONTAINER_A = MODULE + ":ContainerA";

	/** Role delivered on {@link #CONTAINER_A} only. */
	private static final String ROLE_ITEM_CREATOR = MODULE + ".ItemCreator";

	/** Type excluded from access control. */
	private static final String UNSECURED = MODULE + ":Unsecured";

	/** Type used by the application's code only. */
	private static final String INTERNAL = MODULE + ":Internal";

	/** Specialization of {@link #INTERNAL}. */
	private static final String INTERNAL_SUB = MODULE + ":InternalSub";

	/** Module used by the application's code only. */
	private static final String INTERNAL_MODULE = "TestSecurityCoverageInternal";

	/** Type of {@link #INTERNAL_MODULE}. */
	private static final String IN_MODULE = INTERNAL_MODULE + ":InModule";

	/** Type of {@link #INTERNAL_MODULE} with an internal mark of its own. */
	private static final String MARKED_IN_MODULE = INTERNAL_MODULE + ":MarkedInModule";

	/** Type of {@link #INTERNAL_MODULE} specializing {@link #INTERNAL}. */
	private static final String INTERNAL_SUB_IN_MODULE = INTERNAL_MODULE + ":InternalSubInModule";

	/** The only type of {@link #EXCLUDED_MODULE}. */
	private static final String IGNORED = EXCLUDED_MODULE + ":Ignored";

	/** Composition containing {@link #SINGLE_CONTAINED}. */
	private static final String SINGLES_REFERENCE = MODULE + ":Container#singles";

	/** First composition containing {@link #DOUBLE_CONTAINED}. */
	private static final String DOUBLES_A_REFERENCE = MODULE + ":Container#doublesA";

	/** Second composition containing {@link #DOUBLE_CONTAINED}. */
	private static final String DOUBLES_B_REFERENCE = MODULE + ":OtherContainer#doublesB";

	/** Role delivered by the role rules of the test model. */
	private static final String ROLE_READER = MODULE + ".Reader";

	/** Role that is granted but delivered by no rule. */
	private static final String ROLE_GHOST = MODULE + ".Ghost";

	/** Role delivered on the security root only. */
	private static final String ROLE_ROOT_CREATOR = MODULE + ".RootCreator";

	/** Role delivered on the container of the Create test types only. */
	private static final String ROLE_CONTAINER_CREATOR = MODULE + ".ContainerCreator";

	/** Role delivered on objects of {@link #CREATED_BY_SELF} only. */
	private static final String ROLE_SELF_CREATOR = MODULE + ".SelfCreator";

	private Map<String, TypeCoverage> _coverage;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		_coverage = coverageByType(Set.of(EXCLUDED_MODULE));
	}

	@Override
	protected void tearDown() throws Exception {
		_coverage = null;

		super.tearDown();
	}

	private static Map<String, TypeCoverage> coverageByType(Set<String> excludedModules) {
		return SecurityCoverageAnalysis.newInstance(excludedModules).analyze()
			.stream()
			.collect(Collectors.toMap(coverage -> TLModelUtil.qualifiedName(coverage.type()), Function.identity()));
	}

	public void testCoveredTypeHasNoFinding() {
		TypeCoverage coverage = coverage(COVERED);
		assertEquals(coverage.toString(), CoverageStatus.COVERED, coverage.status());
		assertTrue(coverage.toString(), coverage.findings().isEmpty());
		assertFalse(coverage.roleRules().isEmpty());
		assertEquals(Set.of(ROLE_READER), roleNames(coverage.readRoles()));
	}

	public void testInheritedRoleRuleCoversSpecialization() {
		TypeCoverage coverage = coverage(COVERED_SUB);
		assertEquals(coverage.toString(), CoverageStatus.COVERED, coverage.status());
		assertFalse("The role rule of the generalization is inherited.", coverage.roleRules().isEmpty());
		assertEquals(Set.of(ROLE_READER), roleNames(coverage.readRoles()));
	}

	public void testRoleParentIsRoleSource() {
		TypeCoverage coverage = coverage(CHILD_OF_COVERED);
		assertEquals(coverage.toString(), CoverageStatus.COVERED, coverage.status());
		assertTrue("The type has no role rule of its own.", coverage.roleRules().isEmpty());
		assertEquals(1, coverage.roleParentRules().size());
		assertNull("A type with a role parent rule decides for itself.", coverage.accessParent());
	}

	public void testRoleParentEndingAtAbstractType() {
		TypeCoverage coverage = coverage(CHILD_OF_ABSTRACT);
		assertEquals("A role delivered on a concrete specialization of the abstract end type takes effect.",
			Set.of(), findingKinds(coverage));
		assertEquals(CoverageStatus.COVERED, coverage.status());

		SecurityCoverageAnalysis analysis = SecurityCoverageAnalysis.newInstance(Set.of(EXCLUDED_MODULE));
		assertTrue(analysis.isLiveGrant(coverage.type(), SimpleBoundCommandGroup.READ,
			BoundedRole.getRoleByName(ROLE_ROOT_CREATOR)));
		assertFalse("A role delivered nowhere stays undeliverable.",
			analysis.isLiveGrant(coverage.type(), SimpleBoundCommandGroup.READ,
				BoundedRole.getRoleByName(ROLE_GHOST)));
	}

	/**
	 * A document inherits the roles of the folder owning it through the role parent rule of
	 * {@code tl.folder}.
	 */
	public void testDocumentInheritsRolesOfOwningFolder() {
		TypeCoverage coverage = coverage("tl.folder:Document");
		assertFalse(coverage.toString(), coverage.hasFinding(FindingKind.NO_ROLE_SOURCE));
		assertEquals(List.of("FolderForDocument"),
			coverage.roleParentRules().stream().map(NavigationRule::getId).toList());

		SecurityCoverageAnalysis analysis = SecurityCoverageAnalysis.newInstance(Set.of(EXCLUDED_MODULE));
		assertTrue("A role the owning folder holds is held on its documents.",
			analysis.isLiveGrant(coverage.type(), SimpleBoundCommandGroup.READ,
				BoundedRole.getRoleByName(ROLE_ROOT_CREATOR)));
		assertFalse("A role delivered nowhere stays undeliverable.",
			analysis.isLiveGrant(coverage.type(), SimpleBoundCommandGroup.READ,
				BoundedRole.getRoleByName(ROLE_GHOST)));
	}

	public void testPartGrantCoversType() {
		TypeCoverage coverage = coverage(PART_ONLY);
		assertEquals("An attribute grant implies Discover on the type.", Set.of(), findingKinds(coverage));
	}

	public void testTypeWithoutRoleSourceAndWithoutGrant() {
		TypeCoverage coverage = coverage(ORPHAN);
		assertEquals(coverage.toString(), CoverageStatus.INCOMPLETE, coverage.status());
		assertEquals(Set.of(FindingKind.NO_ROLE_SOURCE, FindingKind.NO_READ_GRANT), findingKinds(coverage));
		assertNull("A type held in no composition has no default access parent.", coverage.accessParent());

		CoverageFinding finding = singleFinding(coverage, FindingKind.NO_ROLE_SOURCE);
		assertNotNull(finding.getMessage());
	}

	public void testCompositionPartWithoutAccessParent() {
		TypeCoverage coverage = coverage(SINGLE_CONTAINED);
		assertNull("A composition part has an access parent only by configuration.", coverage.accessParent());
		assertEquals(coverage.toString(), CoverageStatus.INCOMPLETE, coverage.status());
		assertEquals(Set.of(FindingKind.NO_ROLE_SOURCE, FindingKind.NO_READ_GRANT), findingKinds(coverage));
		assertEquals(List.of(SINGLES_REFERENCE), qualifiedNames(coverage.containerReferences()));

		CoverageFinding finding = singleFinding(coverage, FindingKind.NO_ROLE_SOURCE);
		assertEquals("The finding names the compositions holding the type.",
			I18NConstants.NO_ROLE_SOURCE_PART__TYPE_CONTAINERS.getKey(), finding.getMessage().plain().getKey());
	}

	public void testPartOfSeveralCompositionsDelegatesToContainer() {
		TypeCoverage coverage = coverage(DOUBLE_CONTAINED);
		assertEquals(coverage.toString(), CoverageStatus.DELEGATED, coverage.status());
		assertSame("Several compositions are no ambiguity: the container holding the object decides.",
			ContainerRelation.ANY, coverage.accessParent());
		assertEquals(List.of(DOUBLES_A_REFERENCE, DOUBLES_B_REFERENCE),
			qualifiedNames(coverage.containerReferences()));
	}

	public void testChainOfCompositionParts() {
		assertEquals(CoverageStatus.DELEGATED, coverage(PART_OF_COVERED).status());
		assertEquals(CoverageStatus.DELEGATED, coverage(SUB_PART).status());
	}

	public void testModuleGrantIsNotIgnored() {
		TypeCoverage modulePart = coverage(MODULE_PART);
		assertEquals("A grant of the module entry only is no ignored grant of the type: " + modulePart,
			Set.of(), findingKinds(modulePart));
		assertEquals(CoverageStatus.DELEGATED, modulePart.status());

		TypeCoverage ownGrantPart = coverage(OWN_GRANT_PART);
		CoverageFinding finding = singleFinding(ownGrantPart, FindingKind.IGNORED_GRANT);
		assertEquals("Only the grant of the type itself is reported: " + finding,
			SimpleBoundCommandGroup.WRITE, finding.getOperation());
	}

	public void testConfiguredAccessParentBackwards() {
		TypeCoverage coverage = coverage(EXPLICIT_PART);
		ContainerRelation parent = (ContainerRelation) coverage.accessParent();
		assertEquals("A composition is navigated backwards to the container.", EXPLICIT_PARTS_REFERENCE,
			TLModelUtil.qualifiedName(parent.composition()));

		assertEquals("The role rule applying to the type is shadowed by the access parent: " + coverage,
			CoverageStatus.INCOMPLETE, coverage.status());
		CoverageFinding finding = singleFinding(coverage, FindingKind.SHADOWED_RULES);
		assertEquals(List.of(SHADOWED_RULE_ID), finding.getRuleIds());
	}

	public void testConfiguredAccessParentForwards() {
		TypeCoverage coverage = coverage(LINKED);
		assertEquals(coverage.toString(), CoverageStatus.DELEGATED, coverage.status());
		TargetRelation parent = (TargetRelation) coverage.accessParent();
		assertEquals("A to-one reference of the type is navigated forwards.", TARGET_REFERENCE,
			TLModelUtil.qualifiedName(parent.reference()));
		assertTrue("The type is held in no composition.", coverage.containerReferences().isEmpty());
	}

	public void testConfiguredAnyContainer() {
		TypeCoverage coverage = coverage(ANY_CONTAINER_PART);
		assertSame("Without a reference, the container holding the object decides; configured, not the default.",
			ContainerRelation.ANY, coverage.accessParent());

		CoverageFinding finding = singleFinding(coverage, FindingKind.SHADOWED_RULES);
		assertEquals(List.of(ANY_CONTAINER_RULE_ID), finding.getRuleIds());
	}

	/**
	 * A type deciding by any of several access parents delegates like a type with a single one, and
	 * its label names every candidate.
	 */
	public void testAnyOfType() {
		TypeCoverage coverage = coverage(ANY_OF_PART);
		assertEquals(coverage.toString(), Set.of(), findingKinds(coverage));
		assertEquals(coverage.toString(), CoverageStatus.DELEGATED, coverage.status());

		AnyOfRelation parent = (AnyOfRelation) coverage.accessParent();
		assertEquals(2, parent.candidates().size());
		Resources resources = Resources.getInstance(Locale.ENGLISH);
		String label = resources.getString(parent.getLabel());
		for (AccessParentFunction candidate : parent.candidates()) {
			String candidateLabel = resources.getString(candidate.getLabel());
			assertTrue("The label names the candidate '" + candidateLabel + "': " + label,
				label.contains(candidateLabel));
		}
		assertTrue("The candidates are set apart from the comma of a restricted candidate: " + label,
			label.contains("; "));
	}

	/**
	 * A type deciding by any of several access parents without a container candidate decides Create
	 * itself, like a type deciding for itself: without a grant of the built-in Create there is no
	 * finding.
	 */
	public void testAnyOfWithoutContainerDecidesCreate() {
		TypeCoverage coverage = coverage("TestAccessParentAnyOf:Node");
		assertFalse(coverage.accessParent().delegates(SimpleBoundCommandGroup.CREATE));
		assertEquals(coverage.toString(), Set.of(), findingKinds(coverage));
	}

	public void testConfiguredContainerTellsDirectionOfRecursiveComposition() {
		ContainerRelation parent = (ContainerRelation) coverage(RECURSIVE).accessParent();
		assertEquals("A composition the type owns is navigated backwards when the container is configured.",
			DETAIL_REFERENCE, TLModelUtil.qualifiedName(parent.composition()));
	}

	public void testSelfSwitchesOffContainerDefault() {
		TypeCoverage coverage = coverage(SELF_DECIDING);
		assertNull("A composition part deciding for itself does not delegate to its container.",
			coverage.accessParent());
		assertEquals(Set.of(ROLE_READER), roleNames(coverage.readRoles()));
	}

	public void testSelfStopsInheritedAccessParent() {
		assertNotNull(coverage(LINKED).accessParent());
		assertNull("The specialization decides for itself instead of inheriting the access parent.",
			coverage(LINKED_SUB).accessParent());
	}

	public void testRestrictedParentWithoutWriteGrant() {
		TypeCoverage coverage = coverage(RESTRICTED_LINKED);
		assertNotNull(coverage.accessParent());
		assertEquals(coverage.toString(), CoverageStatus.INCOMPLETE, coverage.status());
		Set<BoundCommandGroup> ungranted = coverage.findings(FindingKind.UNGRANTED_OPERATION).stream()
			.map(CoverageFinding::getOperation)
			.collect(Collectors.toSet());
		assertEquals("Only the declared operation the type decides itself and grants to nobody: " + coverage,
			Set.of(SimpleBoundCommandGroup.FINISH_NAME),
			ungranted.stream().map(BoundCommandGroup::getID).collect(Collectors.toSet()));
		assertFalse("Read is decided by the access parent: " + coverage,
			ungranted.contains(SimpleBoundCommandGroup.READ));
		assertFalse("A built-in operation is not reported, as for a type deciding for itself: " + coverage,
			ungranted.contains(SimpleBoundCommandGroup.WRITE));
		assertFalse("Read is decided by the access parent: " + coverage,
			coverage.hasFinding(FindingKind.NO_READ_GRANT));
		assertFalse("Without grants of its own, the type needs no role source: " + coverage,
			coverage.hasFinding(FindingKind.NO_ROLE_SOURCE));
		assertFalse("The type has no role rules to shadow: " + coverage,
			coverage.hasFinding(FindingKind.SHADOWED_RULES));
	}

	public void testRestrictedParentWithoutReadGrant() {
		TypeCoverage coverage = coverage(RESTRICTED_WRITE);
		assertNotNull(coverage.accessParent());
		assertTrue("Read is decided by the type itself, which grants it to nobody: " + coverage,
			coverage.hasFinding(FindingKind.NO_READ_GRANT));
		assertFalse("Without grants of its own, the type needs no role source: " + coverage,
			coverage.hasFinding(FindingKind.NO_ROLE_SOURCE));
	}

	public void testDeadGrant() {
		TypeCoverage coverage = coverage(DEAD_GRANT);
		assertEquals(coverage.toString(), Set.of(FindingKind.DEAD_GRANT), findingKinds(coverage));

		CoverageFinding finding = singleFinding(coverage, FindingKind.DEAD_GRANT);
		assertEquals(SimpleBoundCommandGroup.READ, finding.getOperation());
		assertEquals(Set.of(ROLE_GHOST), roleNames(finding.getRoles()));
	}

	public void testCreateWithoutContainerCheckedOnRoot() {
		TypeCoverage coverage = coverage(CREATED_AT_ROOT);
		assertEquals("A role delivered on the security root takes effect for Create without a container.",
			Set.of(), findingKinds(coverage));
	}

	public void testCreateWithoutContainerNotCheckedOnType() {
		TypeCoverage coverage = coverage(CREATED_BY_SELF);
		assertEquals(coverage.toString(), Set.of(FindingKind.DEAD_GRANT), findingKinds(coverage));

		CoverageFinding finding = singleFinding(coverage, FindingKind.DEAD_GRANT);
		assertEquals(SimpleBoundCommandGroup.CREATE, finding.getOperation());
		assertEquals("A role delivered on the created type does not count for Create.",
			Set.of(ROLE_SELF_CREATOR), roleNames(finding.getRoles()));
		assertEquals(I18NConstants.DEAD_CREATE_GRANT__TYPE_OPERATION_ROLES_CONTEXTS.getKey(),
			finding.getMessage().plain().getKey());
	}

	public void testCreateInContainerCheckedOnContainer() {
		assertEquals("A role delivered on the container takes effect for Create.", Set.of(),
			findingKinds(coverage(CREATED_IN_CONTAINER)));
	}

	public void testCreateInCompositionOfGeneralization() {
		assertEquals("A composition to a generalization holds the specialization as well.", Set.of(),
			findingKinds(coverage(CREATED_SPECIAL)));
	}

	public void testCreateInContainerCheckedOnRoot() {
		assertEquals("A type in a composition may also be created without context, on the security root.",
			Set.of(), findingKinds(coverage(CREATED_IN_CONTAINER_AT_ROOT)));
	}

	public void testCreateCheckedOnReferencedType() {
		assertEquals("An object the type references may be the context of its creation.", Set.of(),
			findingKinds(coverage(CREATED_AT_REFERENCED)));
	}

	public void testCreateCheckedOnInverseReferencedType() {
		assertEquals("An object referencing the type through a reference with an inverse may be the context.",
			Set.of(), findingKinds(coverage(CREATED_AT_INVERSE)));
	}

	public void testCreateInOverriddenComposition() {
		assertEquals("The composition narrowed down by the specialization holding the type counts.", Set.of(),
			findingKinds(coverage(ITEM_A)));

		TypeCoverage coverage = coverage(ITEM_B);
		CoverageFinding finding = singleFinding(coverage, FindingKind.DEAD_GRANT);
		assertEquals(SimpleBoundCommandGroup.CREATE, finding.getOperation());
		assertEquals("A container narrowing the composition down to another type does not hold the type.",
			Set.of(ROLE_ITEM_CREATOR), roleNames(finding.getRoles()));
		assertEquals(String.join(", ", ROOT_TYPE, CONTAINER_B, "tl.accounts:Person"),
			finding.getMessage().arguments()[3]);
	}

	public void testReadNotCheckedOnRoot() {
		TypeCoverage coverage = coverage(READ_AT_ROOT);
		assertEquals(coverage.toString(), Set.of(FindingKind.DEAD_GRANT), findingKinds(coverage));

		CoverageFinding finding = singleFinding(coverage, FindingKind.DEAD_GRANT);
		assertEquals(SimpleBoundCommandGroup.READ, finding.getOperation());
		assertEquals("Only Create is checked on the security root.", Set.of(ROLE_ROOT_CREATOR),
			roleNames(finding.getRoles()));
	}

	public void testLiveGrant() {
		SecurityCoverageAnalysis analysis = SecurityCoverageAnalysis.newInstance(Set.of(EXCLUDED_MODULE));
		TLClass createdAtRoot = coverage(CREATED_AT_ROOT).type();
		BoundedRole rootCreator = BoundedRole.getRoleByName(ROLE_ROOT_CREATOR);
		assertTrue(analysis.isLiveGrant(createdAtRoot, SimpleBoundCommandGroup.CREATE, rootCreator));
		assertFalse(analysis.isLiveGrant(createdAtRoot, SimpleBoundCommandGroup.READ, rootCreator));

		TLClass createdBySelf = coverage(CREATED_BY_SELF).type();
		BoundedRole selfCreator = BoundedRole.getRoleByName(ROLE_SELF_CREATOR);
		assertFalse(analysis.isLiveGrant(createdBySelf, SimpleBoundCommandGroup.CREATE, selfCreator));
		assertTrue(analysis.isLiveGrant(createdBySelf, SimpleBoundCommandGroup.READ, selfCreator));

		TLClass createdSpecial = coverage(CREATED_SPECIAL).type();
		assertTrue(analysis.isLiveGrant(createdSpecial, SimpleBoundCommandGroup.CREATE,
			BoundedRole.getRoleByName(ROLE_CONTAINER_CREATOR)));
	}

	public void testTypeWithoutSecurityHasNoFinding() {
		TypeCoverage coverage = coverage(UNSECURED);
		assertTrue("The type is excluded from access control.", coverage.withoutSecurity());
		assertEquals(coverage.toString(), CoverageStatus.EXEMPT, coverage.status());
		assertTrue(coverage.toString(), coverage.findings().isEmpty());
	}

	public void testInternalTypeHasNoFinding() {
		TypeCoverage coverage = coverage(INTERNAL);
		assertTrue("The type is used by the application's code only.", coverage.internal());
		assertFalse("An internal type is access controlled.", coverage.withoutSecurity());
		assertEquals(coverage.toString(), CoverageStatus.EXEMPT, coverage.status());
		assertTrue(coverage.toString(), coverage.findings().isEmpty());
	}

	public void testInternalMarkOfTheTypeItself() {
		TypeCoverage coverage = coverage(INTERNAL);
		assertSame(coverage.type(), coverage.internalOrigin());
	}

	public void testInternalMarkOfAGeneralization() {
		assertSame("The mark is inherited from the generalization.", coverage(INTERNAL).type(),
			coverage(INTERNAL_SUB).internalOrigin());
	}

	public void testInternalMarkOfTheModule() {
		TypeCoverage coverage = coverage(IN_MODULE);
		assertSame("The mark is the one of the module.", coverage.type().getModule(), coverage.internalOrigin());
	}

	public void testOwnInternalMarkWinsOverTheModule() {
		TypeCoverage coverage = coverage(MARKED_IN_MODULE);
		assertSame("The mark of the type's own is the one to drop.", coverage.type(), coverage.internalOrigin());
	}

	public void testMarkOfAGeneralizationWinsOverTheModule() {
		assertSame("The origin does not depend on the order of the configuration.", coverage(INTERNAL).type(),
			coverage(INTERNAL_SUB_IN_MODULE).internalOrigin());
	}

	public void testExcludedModuleIsNotAnalyzed() {
		assertFalse("The type of an excluded module must not be part of the result.",
			_coverage.containsKey(IGNORED));

		Map<String, TypeCoverage> all = coverageByType(Set.of());
		assertTrue("Without the exclusion the type is analyzed.", all.containsKey(IGNORED));
		assertTrue(all.get(IGNORED).hasFinding(FindingKind.NO_ROLE_SOURCE));
	}

	public void testAbstractTypesAreNotAnalyzed() {
		for (TypeCoverage coverage : _coverage.values()) {
			assertFalse("An abstract type has no objects: " + coverage, coverage.type().isAbstract());
		}
	}

	/**
	 * A grant of an operation the access parent decides alone is reported as ignored; with the
	 * object itself as candidate of the access parent, the grants decide as well.
	 */
	public void testIgnoredGrant() {
		TypeCoverage entry = coverage("TestAccessParentOperations:Entry");
		CoverageFinding finding = singleFinding(entry, FindingKind.IGNORED_GRANT);
		assertEquals(SimpleBoundCommandGroup.READ, finding.getOperation());
		assertEquals("Inherited from the generalization.", Set.of("TestAccessParentOperations.EntryEditor"),
			roleNames(finding.getRoles()));
		assertEquals(CoverageStatus.INCOMPLETE, entry.status());

		TypeCoverage session = coverage("TestAccessParentAnyOf:Session");
		assertFalse("The grants of a type naming itself as candidate decide: " + session,
			session.hasFinding(FindingKind.IGNORED_GRANT));
		assertEquals(session.toString(), CoverageStatus.DELEGATED, session.status());
	}

	/**
	 * A type deciding itself beside an access parent delegating every operation has a role source
	 * through the access parent; its grant no rule delivers is a dead grant.
	 */
	public void testSelfCandidateWithoutRoleRule() {
		TypeCoverage coverage = coverage("TestAccessParentAnyOf:SelfPart");
		assertFalse("The folder decides every operation as well: " + coverage,
			coverage.hasFinding(FindingKind.NO_ROLE_SOURCE));
		CoverageFinding finding = singleFinding(coverage, FindingKind.DEAD_GRANT);
		assertEquals(SimpleBoundCommandGroup.READ, finding.getOperation());
	}

	/**
	 * A type naming itself as candidate of an access parent without having any grant is delegated
	 * completely, as if the access parent were its only candidate.
	 */
	public void testSelfCandidateWithoutGrants() {
		TypeCoverage bare = coverage("TestAccessParentAnyOf:BarePart");
		TypeCoverage direct = coverage("TestAccessParentAnyOf:Direct");
		assertEquals(bare.toString(), direct.status(), bare.status());
		assertEquals(bare.toString(), CoverageStatus.DELEGATED, bare.status());
		assertTrue("No finding: " + bare, bare.findings().isEmpty());
	}

	private TypeCoverage coverage(String qualifiedTypeName) {
		TypeCoverage result = _coverage.get(qualifiedTypeName);
		assertNotNull("No coverage computed for '" + qualifiedTypeName + "'.", result);
		assertEquals(qualifiedTypeName, TLModelUtil.qualifiedName(result.type()));
		return result;
	}

	private static CoverageFinding singleFinding(TypeCoverage coverage, FindingKind kind) {
		List<CoverageFinding> findings = coverage.findings(kind);
		assertEquals("Expected exactly one " + kind + " finding in " + coverage, 1, findings.size());
		return findings.get(0);
	}

	private static Set<FindingKind> findingKinds(TypeCoverage coverage) {
		return coverage.findings().stream().map(CoverageFinding::getKind).collect(Collectors.toSet());
	}

	private static Set<String> roleNames(Set<BoundedRole> roles) {
		return roles.stream().map(BoundedRole::getName).collect(Collectors.toSet());
	}

	private static List<String> qualifiedNames(List<? extends TLModelPart> parts) {
		return parts.stream().map(TLModelUtil::qualifiedName).toList();
	}

	/** Return the suite of tests to perform. */
	public static Test suite() {
		return ElementWebTestSetup.createElementWebTestSetup(new TestSuite(TestSecurityCoverageAnalysis.class));
	}

}
