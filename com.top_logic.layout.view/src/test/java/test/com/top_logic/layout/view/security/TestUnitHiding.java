/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.security;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.layout.view.form.RecordingScope;

import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.layout.view.element.ContentControls;
import com.top_logic.layout.view.element.UnitVisibility;
import com.top_logic.layout.view.element.VisibilityCondition;
import com.top_logic.layout.view.element.WithVisibility;
import com.top_logic.layout.view.security.AccessChecks;
import com.top_logic.layout.view.security.AccessControl;
import com.top_logic.layout.view.security.DeniedUnitDisplay;
import com.top_logic.layout.view.security.UnitAccess;
import com.top_logic.layout.view.security.UnitHiding;
import com.top_logic.layout.view.security.WithAccessControl;
import com.top_logic.model.TLObject;
import com.top_logic.model.listen.ModelScope;

/**
 * Tests that the {@link UnitHiding} of a UI unit with an access check follows the roles the user
 * gains and loses in the session: a unit whose operation the user can perform on no object is left
 * out, and it is shown once a commit gives the user a role granting the operation.
 */
public class TestUnitHiding extends AbstractModelAccessTest {

	/** The channel the checks and conditions read their object from. */
	private static final String OBJECT_CHANNEL = "object";

	private RecordingScope _scope;

	private ViewChannel _object;

	private ViewContext _context;

	/** A project the test makes {@link #_roleless} responsible for. */
	private TLObject _ownProject;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_scope = new RecordingScope();
		_object = new DefaultViewChannel(OBJECT_CHANNEL);
		_context = new DefaultViewContext(new ScopedReactContext(_scope));
		_context.registerChannel(OBJECT_CHANNEL, _object);
		_ownProject = newObject(qualified(PROJECT), "ownProject");
	}

	@Override
	protected void tearDown() throws Exception {
		_ownProject = null;
		_context = null;
		_object = null;
		_scope = null;
		super.tearDown();
	}

	/**
	 * Tests that a unit hidden from a user holding no role granting its operation is shown after a
	 * commit giving the user such a role, and hidden again after a commit taking it away.
	 */
	public void testFollowsGainedAndLostRole() throws ConfigurationException {
		becomeUser(_roleless);
		_object.set(_ownProject);
		UnitHiding hiding = hiding(onProject(FINISH, DeniedUnitDisplay.HIDE));
		assertTrue("The user may finish no project.", hiding.isHidden());

		List<Boolean> changes = new ArrayList<>();
		ReactControl container = attachedContainer(hiding, changes);
		assertEquals("A unit with an access check observes all objects.", 1, _scope.globalListeners().size());

		setResponsible(_roleless);
		assertEquals("The role is gained by the commit.", List.of(Boolean.FALSE), changes);
		assertFalse(hiding.isHidden());

		setResponsible(null);
		assertEquals("The role is lost by the commit.", List.of(Boolean.FALSE, Boolean.TRUE), changes);
		assertTrue(hiding.isHidden());

		container.cleanupTree();
		assertEquals("The observation ends with the container.", 0, _scope.globalListeners().size());
	}

	/**
	 * Tests that a unit showing a placeholder while denied is still left out while the user can
	 * perform its operation on no object, and shown once the user gains a role granting it on some
	 * object - even one other than the unit's object.
	 */
	public void testPlaceholderUnitFollowsRole() throws ConfigurationException {
		becomeUser(_roleless);
		_object.set(_project);
		UnitHiding hiding = hiding(onProject(FINISH, DeniedUnitDisplay.PLACEHOLDER));
		assertNotNull("A unit with an access check can be left out.", hiding);
		assertTrue(hiding.isHidden());

		List<Boolean> changes = new ArrayList<>();
		attachedContainer(hiding, changes);

		setResponsible(_roleless);
		assertEquals("The unit is offered and shows its placeholder on the project of another user.",
			List.of(Boolean.FALSE), changes);
	}

	/**
	 * Tests that a role gained while the container was detached is caught up when it is attached
	 * again.
	 */
	public void testCatchesUpOnAttach() throws ConfigurationException {
		becomeUser(_roleless);
		_object.set(_ownProject);
		UnitHiding hiding = hiding(onProject(FINISH, DeniedUnitDisplay.HIDE));

		List<Boolean> changes = new ArrayList<>();
		ReactControl container = attachedContainer(hiding, changes);
		container.detach();
		assertEquals("Nothing is observed while detached.", 0, _scope.globalListeners().size());

		setResponsible(_roleless);
		assertEquals(List.of(), changes);

		container.attach();
		assertEquals("The gained role is caught up.", List.of(Boolean.FALSE), changes);
	}

	/**
	 * Tests that a unit without access check is decided by its visibility condition only, and does
	 * not observe the commits.
	 */
	public void testUnitWithoutAccessCheckUnaffected() throws ConfigurationException {
		becomeUser(_roleless);
		_object.set(_ownProject);
		UnitHiding hiding = AccessChecks.hiding(null, UnitVisibility.bind(isProject(), _context), _context);
		assertFalse(hiding.isHidden());

		List<Boolean> changes = new ArrayList<>();
		attachedContainer(hiding, changes);
		assertEquals("A unit without access check observes no commits.", 0, _scope.globalListeners().size());

		setResponsible(_roleless);
		assertEquals(List.of(), changes);
		assertFalse(hiding.isHidden());
	}

	private ReactControl attachedContainer(UnitHiding hiding, List<Boolean> changes) {
		ReactControl container = ContentControls.toControl(List.of(), _context);
		hiding.bind(container, changes::add);
		container.attach();
		return container;
	}

	/**
	 * Makes the given person responsible for {@link #_ownProject} in a transaction of its own and
	 * reports the change as the scope of a browser window does after the commit.
	 */
	private void setResponsible(Object person) {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			_ownProject.tUpdateByName(RESPONSIBLE, person);
			tx.commit();
		}
		_scope.reportUpdate(_ownProject);
	}

	private UnitHiding hiding(String accessControl) throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestUnitHiding.class);
		UnitAccess access = UnitAccess.create(context,
			(AccessControl) parse(context, WithAccessControl.ACCESS_CONTROL, AccessControl.class, accessControl));
		context.checkErrors();
		return AccessChecks.hiding(access, null, _context);
	}

	private static UnitVisibility isProject() throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestUnitHiding.class);
		UnitVisibility result = UnitVisibility.create((VisibilityCondition) parse(context,
			WithVisibility.VISIBILITY, VisibilityCondition.class,
			"<visibility inputs='object' expr='$object.instanceOf(`" + qualified(PROJECT) + "`)'/>"));
		context.checkErrors();
		return result;
	}

	private static Object parse(DefaultInstantiationContext context, String tag, Class<?> configType, String xml)
			throws ConfigurationException {
		Map<String, ConfigurationDescriptor> descriptors = new HashMap<>();
		descriptors.put(tag, TypedConfiguration.getConfigurationDescriptor(configType));
		ConfigurationReader reader = new ConfigurationReader(context, descriptors);
		reader.setSource(CharacterContents.newContent(xml));
		return reader.read();
	}

	private static String onProject(String operation, DeniedUnitDisplay denied) {
		return "<access-control operation='" + operation + "' inputs='object' object='$object' type='"
			+ qualified(PROJECT) + "' denied='" + denied.getExternalName() + "'/>";
	}

	/**
	 * React context whose {@link ModelScope} is the one the test reports changes through.
	 */
	private static final class ScopedReactContext extends DefaultReactContext {

		private final ModelScope _modelScope;

		ScopedReactContext(ModelScope scope) {
			super("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
			_modelScope = scope;
		}

		@Override
		public ModelScope getModelScope() {
			return _modelScope;
		}
	}

	/**
	 * The test suite.
	 */
	public static Test suite() {
		return suiteWith(TestUnitHiding.class, TypeIndex.Module.INSTANCE, CommandCliqueService.Module.INSTANCE);
	}

}
