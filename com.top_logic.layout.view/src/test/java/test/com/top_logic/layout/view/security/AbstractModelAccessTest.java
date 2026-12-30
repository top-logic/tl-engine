/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.security;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import junit.framework.Test;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.CustomPropertiesDecorator;
import test.com.top_logic.basic.CustomPropertiesSetup;
import test.com.top_logic.basic.TestUtils;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;
import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.base.services.InitialRolesManager;
import com.top_logic.basic.module.BasicRuntimeModule;
import com.top_logic.basic.util.ResKeyTemplate;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.execution.service.CommandApprovalService;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * Base class for tests of the view layer that depend on the model access rights.
 *
 * <p>
 * The tests run against the test model {@value #MODULE} with the access rights configured in
 * {@value #CONFIG_FILE} (and its typed counterpart), next to this class. That configuration is
 * installed for the suites built with {@link #suite(Class)} only, the default test application of
 * the module stays unchanged.
 * </p>
 *
 * <p>
 * The model and its rights:
 * </p>
 * <ul>
 * <li>{@value #PROJECT}: a top-level type. The account in {@value #RESPONSIBLE} holds the role
 * {@value #ROLE_RESPONSIBLE} on the project, which grants read, write, create, delete and the custom
 * command group {@value #FINISH}. Writing
 * {@value #SECRET} is denied for every role. The {@link CommandApprovalService} refuses writing a
 * project named {@value #FROZEN} (disabled, with a reason) and deleting it (hidden), writing and
 * deleting a project named {@value #REVIEWED} or {@value #AUDITED}, and creating in a project named
 * {@value #COMPLETED} (disabled, with a reason) or {@value #ARCHIVED} (hidden). The command ID
 * {@value #END_REVIEW} is excluded from the rules about the review and about the completed project, but
 * not from a second rule refusing to write the {@value #AUDITED} project. The account in
 * {@value #VIEWER} holds the role {@value #ROLE_VIEWER} on the project, which grants read only.
 * Reading {@value #BUDGET} and the boolean {@value #APPROVED} are granted to
 * {@value #ROLE_RESPONSIBLE} only, reading {@value #CLASSIFIED} to no role, reading the reference
 * {@value #SPONSOR} to {@value #ROLE_RESPONSIBLE} only. Writing {@value #RATING} is granted to {@value #ROLE_VIEWER} only.
 * Reading {@value #ESTIMATE} and the reference {@value #ESTIMATED_CATEGORIES} is granted to
 * {@value #ROLE_RESPONSIBLE} only, writing them to {@value #ROLE_VIEWER} as well.
 * The attribute {@value #CODE} is read-only by its display annotation, and writing it is granted to
 * {@value #ROLE_VIEWER} only.</li>
 * <li>{@value #TASK}: the type of the composition {@value #TASKS} of a project and of the composition
 * <code>subtasks</code> of a task. A task inherits the role {@value #ROLE_RESPONSIBLE} from its
 * project or task, with the same grants. Its reference
 * {@value #CREATED_IN} defaults to the context the task is created in. Writing its attribute
 * <code>note</code> is granted to {@value #ROLE_RESPONSIBLE} only, writing its {@value #SECRET}
 * (with a constant default) to no role. Its attribute {@value #VIEW} stores a view configuration
 * (datatype {@code tl.view:ViewDefinition}), with the rights of the task.</li>
 * <li>{@value #STEP}: the type of the compositions {@value #STEPS} of a project and
 * {@value #SUBSTEPS} of a step. A step has its container as access parent. Writing its attribute
 * <code>note</code> is granted to {@value #ROLE_RESPONSIBLE} only, writing its {@value #SECRET} to no
 * role. Writing its composition {@value #LOCKED_ITEMS} is granted to no role either.</li>
 * <li>{@value #ITEM}: the type of the compositions {@value #ITEMS} and {@value #LOCKED_ITEMS} of a
 * step, with a mandatory {@value #NAME}. An item has its container as access parent.</li>
 * <li>{@value #CATEGORY}: the type of the references {@value #CATEGORY_REF} and {@value #CATEGORIES}
 * (multiple, unordered) of a project. The account in {@value #READER} holds the role
 * {@value #ROLE_READER}, which grants read on the category and, by a grant of the attribute, writing
 * its {@value #NAME} and its composition <code>attachments</code>. The {@value #VIEWER} of a project referencing a category in {@value #CATEGORY_REF}
 * holds {@value #ROLE_VIEWER} on the category, which grants Discover, and by a grant of the attribute
 * reading its <code>valuation</code>. The {@value #READER} may only write the <code>valuation</code>, and
 * reads the attribute <code>valuationSummary</code> derived from it.</li>
 * <li>{@value #MILESTONE}: the type of the composition {@value #MILESTONES} of a project,
 * {@value #NOTE}: the type of the composition {@value #NOTES} of a category. Both are decided by
 * their container, configured as their access parent. Further compositions of milestones of a project carry display annotations:
 * <code>hiddenMilestones</code> is hidden, <code>fixedMilestones</code> read-only,
 * <code>laterMilestones</code> hidden on creation, and <code>approvedMilestones</code> is hidden by
 * a dynamic visibility while the project is not {@value #APPROVED}.</li>
 * <li>The set of the tasks in the compositions <code>openTasks</code> and <code>closedTasks</code>
 * of a project may be changed by {@value #ROLE_RESPONSIBLE} and {@value #ROLE_VIEWER}, while only
 * {@value #ROLE_RESPONSIBLE} may create and delete a task; <code>closedTasks</code> are read by
 * {@value #ROLE_RESPONSIBLE} only. The compositions <code>ownCategories</code> and
 * <code>viewedCategories</code> (with an attribute view) have the rights of the project, and the
 * reference <code>approvedSponsor</code> has the dynamic visibility of
 * <code>approvedMilestones</code>.</li>
 * <li>{@value #REMARK}: a type whose access parent is computed by a script, so that the types of its
 * access parents are not known statically.</li>
 * <li><code>Report</code>: the type of the compositions <code>reports</code> of a project and of a
 * task. A report decides for itself: it inherits the role {@value #ROLE_RESPONSIBLE} from its
 * project or task, which grants read, write and create, but not to delete a report. This is granted
 * by the role <code>Finisher</code>, which no report inherits. The report in the composition
 * <code>mainReport</code> of a task inherits no role at all.</li>
 * </ul>
 *
 * <p>
 * The fixture created for each test: the {@link #_responsible} user is responsible for
 * {@link #_project} (holding {@link #_task}) and reader of {@link #_category}, but not of
 * {@link #_hiddenCategory}. The {@link #_outsider} holds every role, but on other objects only:
 * the user is responsible for and viewer of {@link #_otherProject} and reader of {@link #_otherCategory}.
 * The {@link #_roleless} user holds no role on any object, and {@link #_root} bypasses the model
 * access rights.
 * </p>
 */
public abstract class AbstractModelAccessTest extends AbstractSearchExpressionTest {

	/** Name of the test model module. */
	protected static final String MODULE = "TestViewModelAccess";

	/** Name of the top-level test type. */
	protected static final String PROJECT = "Project";

	/** Name of the type of the objects in the composition {@link #TASKS}. */
	protected static final String TASK = "Task";

	/** Name of the {@link #TASK} attribute storing a view configuration. */
	protected static final String VIEW = "view";

	/**
	 * Name of the {@link #TASK} reference defaulting to the context the task is created in.
	 */
	protected static final String CREATED_IN = "createdIn";

	/** Name of the type of the objects referenced by {@link #CATEGORY_REF}. */
	protected static final String CATEGORY = "Category";

	/** Name of the <code>name</code> attribute every test type has. */
	protected static final String NAME = "name";

	/** Name of the {@link #PROJECT} attribute nobody but a super-user may write. */
	protected static final String SECRET = "secret";

	/** Name of the {@link #PROJECT} attribute only {@link #ROLE_RESPONSIBLE} may read. */
	protected static final String BUDGET = "budget";

	/** Name of the boolean {@link #PROJECT} attribute only {@link #ROLE_RESPONSIBLE} may read. */
	protected static final String APPROVED = "approved";

	/** Name of the {@link #PROJECT} attribute nobody but a super-user may read. */
	protected static final String CLASSIFIED = "classified";

	/** Name of the {@link #PROJECT} reference to a {@link #CATEGORY} only {@link #ROLE_RESPONSIBLE} may read. */
	protected static final String SPONSOR = "sponsor";

	/**
	 * Name of the {@link #PROJECT} attribute {@link #ROLE_RESPONSIBLE} may read and write, and
	 * {@link #ROLE_VIEWER} may only write.
	 */
	protected static final String ESTIMATE = "estimate";

	/**
	 * Name of the {@link #PROJECT} reference to several {@link #CATEGORY categories} with the rights
	 * of the {@link #ESTIMATE}.
	 */
	protected static final String ESTIMATED_CATEGORIES = "estimatedCategories";

	/** Name of the {@link #PROJECT} attribute only {@link #ROLE_VIEWER} may write. */
	protected static final String RATING = "rating";

	/** Name of the {@link #PROJECT} attribute that is read-only by its display annotation. */
	protected static final String CODE = "code";

	/** Name of the {@link #PROJECT} reference to the account holding {@link #ROLE_VIEWER}. */
	protected static final String VIEWER = "viewer";

	/**
	 * Name of the type of the composition {@link #STEPS} of a {@link #PROJECT}, deciding by its
	 * container (its access parent).
	 */
	protected static final String STEP = "Step";

	/** Name of the {@link #PROJECT} composition of {@link #STEP}s. */
	protected static final String STEPS = "steps";

	/** Name of the {@link #STEP} composition of {@link #STEP}s. */
	protected static final String SUBSTEPS = "substeps";

	/** Name of the {@link #STEP} reference to another {@link #STEP}, which is no composition. */
	protected static final String PREDECESSOR = "predecessor";

	/**
	 * Name of the type of the compositions {@link #ITEMS} and {@link #LOCKED_ITEMS} of a
	 * {@link #STEP}, with a mandatory {@link #NAME}.
	 */
	protected static final String ITEM = "Item";

	/** Name of the {@link #STEP} composition of {@link #ITEM}s. */
	protected static final String ITEMS = "items";

	/** Name of an ordered reference of a {@link #STEP} to {@link #ITEM}s, which is no composition. */
	protected static final String FOCUS_ITEMS = "focusItems";

	/** Name of the {@link #STEP} composition of {@link #ITEM}s nobody may write. */
	protected static final String LOCKED_ITEMS = "lockedItems";

	/**
	 * Name of the type of the composition {@link #MILESTONES} of a {@link #PROJECT}, deciding by
	 * its container as composition part without configuration.
	 */
	protected static final String MILESTONE = "Milestone";

	/** Name of the {@link #PROJECT} composition of {@link #MILESTONE}s. */
	protected static final String MILESTONES = "milestones";

	/**
	 * Name of the type of the composition {@link #NOTES} of a {@link #CATEGORY}, deciding by its
	 * container as composition part without configuration.
	 */
	protected static final String NOTE = "Note";

	/** Name of the {@link #CATEGORY} composition of {@link #NOTE}s. */
	protected static final String NOTES = "notes";

	/**
	 * Name of the type whose access parent is computed by a script, with access parent types not
	 * known statically.
	 */
	protected static final String REMARK = "Remark";

	/** Name of the {@link #PROJECT} reference to the account holding {@link #ROLE_RESPONSIBLE}. */
	protected static final String RESPONSIBLE = "responsible";

	/** Name of the {@link #PROJECT} reference to a {@link #CATEGORY}. */
	protected static final String CATEGORY_REF = "category";

	/** Name of the unordered {@link #PROJECT} reference to several {@link #CATEGORY}s. */
	protected static final String CATEGORIES = "categories";

	/**
	 * Name of the unordered {@link #PROJECT} reference to several {@link #CATEGORY}s that inherits
	 * the value of {@link #CATEGORIES} while it has none of its own.
	 */
	protected static final String INHERITED_CATEGORIES = "inheritedCategories";

	/** Name of the {@link #PROJECT} reference holding the {@link #INHERITED_CATEGORIES} of its own. */
	protected static final String EXPLICIT_CATEGORIES = "explicitCategories";

	/**
	 * Name of the {@link #PROJECT} attribute that inherits the value of {@link #NAME} while it has none
	 * of its own.
	 */
	protected static final String TITLE = "title";

	/** Name of the {@link #PROJECT} attribute holding the {@link #TITLE} of its own. */
	protected static final String EXPLICIT_TITLE = "explicitTitle";

	/** Name of the {@link #PROJECT} composition of {@link #TASK}s. */
	protected static final String TASKS = "tasks";

	/** Name of the {@link #CATEGORY} reference to the account holding {@link #ROLE_READER}. */
	protected static final String READER = "reader";

	/** Name of a {@link #PROJECT} the {@link CommandApprovalService} refuses to write. */
	protected static final String FROZEN = "frozen";

	/**
	 * Name of a {@link #PROJECT} the {@link CommandApprovalService} refuses to write and to delete,
	 * except for the command {@link #END_REVIEW}.
	 */
	protected static final String REVIEWED = "reviewed";

	/**
	 * Name of a {@link #PROJECT} the {@link CommandApprovalService} refuses to write by two rules, only
	 * one of them excluding the command {@link #END_REVIEW}.
	 */
	protected static final String AUDITED = "audited";

	/**
	 * Name of a {@link #PROJECT} the {@link CommandApprovalService} refuses to create objects in,
	 * except for the command {@link #END_REVIEW}.
	 */
	protected static final String COMPLETED = "completed";

	/**
	 * Name of a {@link #PROJECT} the {@link CommandApprovalService} hides the creation of objects in.
	 */
	protected static final String ARCHIVED = "archived";

	/**
	 * Name of a {@link #TASK} the {@link CommandApprovalService} refuses to delete and to create objects
	 * in.
	 */
	protected static final String LOCKED_TASK = "locked";

	/**
	 * Name of a {@link #STEP} whose {@link #ITEMS} an approval rule refuses to modify and to delete.
	 */
	protected static final String LOCKED_STEP = "locked";

	/** The reason the rule for the items of a {@link #LOCKED_STEP} gives. */
	protected static final String STEP_IS_LOCKED = "The step is locked.";

	/** Command ID excluded from approval rules of the {@link CommandApprovalService}. */
	protected static final String END_REVIEW = "endReview";

	/** Name of the custom command group granted on a {@link #PROJECT}. */
	protected static final String FINISH = "Finish";

	/** Role granting everything on a project and its tasks. */
	protected static final String ROLE_RESPONSIBLE = MODULE + ".Responsible";

	/** Role granting read access to a project. */
	protected static final String ROLE_VIEWER = MODULE + ".Viewer";

	/** Role granting read access to a category. */
	protected static final String ROLE_READER = MODULE + ".Reader";

	/**
	 * Name of the untyped configuration file next to this class; the typed configuration file
	 * installing the model and its access rights is derived from it.
	 */
	protected static final String CONFIG_FILE = "ModelAccessTest.xml";

	private final List<Person> _persons = new ArrayList<>();

	/** The super-user, bypassing the model access rights. */
	protected Person _root;

	/** Holds {@link #ROLE_RESPONSIBLE} on {@link #_project} and {@link #ROLE_READER} on {@link #_category}. */
	protected Person _responsible;

	/**
	 * Holds {@link #ROLE_RESPONSIBLE} and {@link #ROLE_VIEWER} on {@link #_otherProject} and
	 * {@link #ROLE_READER} on {@link #_otherCategory}, but no role on {@link #_project},
	 * {@link #_task} and {@link #_category}.
	 */
	protected Person _outsider;

	/** Holds no role on any object. */
	protected Person _roleless;

	/** A category {@link #_responsible} may read. */
	protected TLObject _category;

	/** A category no user but {@link #_root} may read. */
	protected TLObject _hiddenCategory;

	/** The project {@link #_responsible} is responsible for. */
	protected TLObject _project;

	/** The only task of {@link #_project}. */
	protected TLObject _task;

	/** The project {@link #_outsider} is responsible for and viewer of. */
	protected TLObject _otherProject;

	/** The category {@link #_outsider} may read. */
	protected TLObject _otherCategory;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_root = PersonManager.getManager().getRoot();
		_responsible = newPerson("viewModelAccessResponsible");
		_outsider = newPerson("viewModelAccessOutsider");
		_roleless = newPerson("viewModelAccessRoleless");

		_category = newObject(qualified(CATEGORY), "category");
		_hiddenCategory = newObject(qualified(CATEGORY), "hiddenCategory");
		_project = newObject(qualified(PROJECT), "project");
		_otherCategory = newObject(qualified(CATEGORY), "otherCategory");
		_otherProject = newObject(qualified(PROJECT), "otherProject");
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_category.tUpdateByName(READER, _responsible);
			_project.tUpdateByName(RESPONSIBLE, _responsible);
			_project.tUpdateByName(CATEGORY_REF, _category);
			_otherCategory.tUpdateByName(READER, _outsider);
			_otherProject.tUpdateByName(RESPONSIBLE, _outsider);
			_otherProject.tUpdateByName(VIEWER, _outsider);

			_task = DynamicModelService.getFactoryFor(MODULE).createObject(type(TASK));
			_task.tUpdateByName(NAME, "task");
			_project.tUpdateByName(TASKS, List.of(_task));
			tx.commit();
		}
	}

	@Override
	protected void tearDown() throws Exception {
		// Deletes the objects, and with the project its task.
		super.tearDown();
		for (Person person : _persons) {
			TestPerson.deletePersonAndUser(person);
		}
		_persons.clear();
	}

	@Override
	protected boolean checksSecurity() {
		return true;
	}

	private Person newPerson(String name) {
		Person result = TestPerson.createPerson(name);
		_persons.add(result);
		return result;
	}

	/**
	 * The fully qualified name of the test type with the given local name.
	 */
	protected static String qualified(String typeName) {
		return MODULE + TLModelUtil.QUALIFIED_NAME_SEPARATOR + typeName;
	}

	/**
	 * The test type with the given local name.
	 */
	protected static TLClass type(String typeName) {
		return (TLClass) TLModelUtil.findType(model(), qualified(typeName));
	}

	/**
	 * The attribute with the given name of the test type with the given local name.
	 */
	protected static TLStructuredTypePart part(String typeName, String partName) {
		return type(typeName).getPartOrFail(partName);
	}

	/**
	 * Creates a {@link #PROJECT} with the given name {@link #_responsible} is responsible for.
	 */
	protected TLObject newOwnProject(String name) {
		TLObject result = newObject(qualified(PROJECT), name);
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			result.tUpdateByName(RESPONSIBLE, _responsible);
			tx.commit();
		}
		return result;
	}

	/**
	 * Creates an object of the test type with the given local name in the given composition of
	 * the given container, replacing its former contents.
	 *
	 * <p>
	 * The object is deleted with its container.
	 * </p>
	 */
	protected TLObject newPart(TLObject container, String composition, String typeName) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			TLObject result = DynamicModelService.getFactoryFor(MODULE).createObject(type(typeName));
			result.tUpdateByName(NAME, typeName);
			container.tUpdateByName(composition, List.of(result));
			tx.commit();
			return result;
		}
	}

	/**
	 * Gives the given object another name in a transaction of its own, e.g. one the
	 * {@link CommandApprovalService} knows a rule for.
	 */
	protected static void rename(TLObject object, String name) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			object.tUpdateByName(NAME, name);
			tx.commit();
		}
	}

	/**
	 * Asserts that the given action fails with a {@link TopLogicException} reporting the given reason
	 * of a rule of the {@link CommandApprovalService}.
	 */
	protected static void assertVetoed(String expectedReason, Runnable action) {
		try {
			action.run();
		} catch (TopLogicException ex) {
			assertEquals(expectedReason, Resources.getInstance(Locale.ENGLISH).getString(ex.getErrorKey()));
			return;
		}
		fail("Expected the operation to be refused: " + expectedReason);
	}

	/**
	 * Asserts that the given action fails with a {@link TopLogicException} reporting the given
	 * message.
	 */
	protected static void assertRefused(ResKeyTemplate expectedMessage, Runnable action) {
		try {
			action.run();
		} catch (TopLogicException ex) {
			assertEquals(expectedMessage.getKey(), ex.getErrorKey().getKey());
			return;
		}
		fail("Expected the operation to be refused with '" + expectedMessage.getKey() + "'.");
	}

	/**
	 * Creates the suite for the given test class, installing the test model and its access rights
	 * and starting the services deciding about the model access rights.
	 */
	protected static Test suite(Class<? extends AbstractModelAccessTest> testClass) {
		return suiteWith(testClass);
	}

	/**
	 * Creates the suite for the given test class like {@link #suite(Class)} does, additionally
	 * starting the given services.
	 */
	protected static Test suiteWith(Class<? extends AbstractModelAccessTest> testClass,
			BasicRuntimeModule<?>... additionalModules) {
		List<BasicRuntimeModule<?>> modules = new ArrayList<>(List.of(
			AccessManager.Module.INSTANCE,
			TLSecurityDeviceManager.Module.INSTANCE,
			InitialRolesManager.Module.INSTANCE,
			SecurityConfigurationService.Module.INSTANCE,
			CommandApprovalService.Module.INSTANCE));
		modules.addAll(List.of(additionalModules));
		Test kbTest = KBSetup.getSingleKBTest(testClass,
			ServiceTestSetup.createStarterFactoryForModules(
				getModules(modules.toArray(new BasicRuntimeModule<?>[modules.size()]))));
		String configFile = CustomPropertiesDecorator.createFileName(AbstractModelAccessTest.class, CONFIG_FILE);
		return TLTestSetup.createTLTestSetup(TestUtils.doNotMerge(new CustomPropertiesSetup(kbTest, configFile, true)));
	}

}
