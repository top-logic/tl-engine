/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.db2;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Optional;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResKey;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.access.DeleteConstraint;
import com.top_logic.model.annotate.persistency.TLDeleteConstraints;
import com.top_logic.model.annotate.util.AttributeSettings;
import com.top_logic.model.impl.TLModelImpl;
import com.top_logic.model.impl.TransientTLObjectImpl;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.execution.DeleteVetoDisabledRule;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.tool.execution.I18NConstants;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests the {@link DeleteChecker} and the {@link DeleteVetoDisabledRule} using it.
 */
public class TestDeleteChecker extends TestCase {

	private static final ResKey OBJECT_VETO = ResKey.forTest("test.deleteChecker.object");

	private static final ResKey BASE_VETO = ResKey.forTest("test.deleteChecker.base");

	private static final ResKey SUB_VETO = ResKey.forTest("test.deleteChecker.sub");

	/** Type with a {@link BaseConstraint}. */
	private TLClass _base;

	/** Specialization of {@link #_base} without constraints of its own. */
	private TLClass _inheriting;

	/** Specialization of {@link #_base} with an additional {@link SubConstraint}. */
	private TLClass _adding;

	/** Specialization of {@link #_base} replacing its constraint by a {@link SubConstraint}. */
	private TLClass _overriding;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		TLModule module = TLModelUtil.addModule(new TLModelImpl(), "TestDeleteChecker");
		_base = TLModelUtil.addClass(module, "Base");
		annotate(_base, BaseConstraint.class, false);
		_inheriting = specialization(module, "Inheriting");
		_adding = specialization(module, "Adding");
		annotate(_adding, SubConstraint.class, false);
		_overriding = specialization(module, "Overriding");
		annotate(_overriding, SubConstraint.class, true);
		BaseConstraint._instances = 0;
	}

	private TLClass specialization(TLModule module, String name) {
		TLClass result = TLModelUtil.addClass(module, name);
		result.getGeneralizations().add(_base);
		return result;
	}

	private static void annotate(TLClass type, Class<? extends DeleteConstraint> constraint, boolean override)
			throws ConfigurationException {
		TLDeleteConstraints annotation = TypedConfiguration.newConfigItem(TLDeleteConstraints.class);
		annotation.update(annotation.descriptor().getProperty("override"), override);
		annotation.getValue().add(TypedConfiguration.createConfigItemForImplementationClass(constraint));
		type.setAnnotation(annotation);
	}

	/** An object without veto and constraint violation can be deleted. */
	public void testNoVeto() {
		assertVeto(null, new Obj(_base), new Obj(_inheriting), new Obj(_adding), new Obj(_overriding));
		assertVeto(null);
	}

	/** The veto of the object itself comes before the constraints of its type. */
	public void testObjectVeto() {
		assertVeto(OBJECT_VETO, new Obj(_base).vetoing().violating(BASE_VETO));
	}

	/** A constraint of the type of the object. */
	public void testTypeConstraint() {
		assertVeto(BASE_VETO, new Obj(_base).violating(BASE_VETO));
	}

	/** A constraint of a generalization, alone and together with those of the type itself. */
	public void testInheritedConstraint() {
		assertVeto(BASE_VETO, new Obj(_inheriting).violating(BASE_VETO));
		assertVeto(BASE_VETO, new Obj(_adding).violating(BASE_VETO));
		assertVeto(SUB_VETO, new Obj(_adding).violating(SUB_VETO));
	}

	/** Overriding constraints replace the inherited ones. */
	public void testOverride() {
		assertVeto(null, new Obj(_overriding).violating(BASE_VETO));
		assertVeto(SUB_VETO, new Obj(_overriding).violating(SUB_VETO));
	}

	/** An object without type, or whose type is deleted, is not checked. */
	public void testNoValidType() {
		TLClass deletedType = (TLClass) Proxy.newProxyInstance(getClass().getClassLoader(),
			new Class<?>[] { TLClass.class }, (proxy, method, args) -> {
				if (method.getName().equals("tValid")) {
					return false;
				}
				throw new UnsupportedOperationException(method.getName());
			});
		assertVeto(null, new Obj(null).vetoing(), new Obj(deletedType).vetoing());
	}

	/**
	 * The first refusal decides, the reason names its object, and the constraints of a type are created
	 * once for all objects.
	 */
	public void testMultipleObjects() {
		Obj vetoing = new Obj(_base).vetoing();
		assertVeto(I18NConstants.ERROR_DELETE_REFUSED__OBJECT_REASON.fill(vetoing, OBJECT_VETO), new Obj(_base),
			new Obj(_inheriting), vetoing, new Obj(_base).violating(BASE_VETO));
		assertVeto(I18NConstants.ERROR_DELETE_REFUSED__OBJECT_REASON.fill(vetoing, OBJECT_VETO), vetoing,
			new Obj(_base));

		BaseConstraint._instances = 0;
		DeleteVetoDisabledRule.deletability(List.of(new Obj(_base), new Obj(_inheriting), new Obj(_base)));
		assertEquals(1, BaseConstraint._instances);
	}

	/** Something without a type - a link deleted with the object - is no further object to the user. */
	public void testSingleObjectWithLinks() {
		assertVeto(OBJECT_VETO, new Obj(null), new Obj(_base).vetoing(), new Obj(null));
	}

	/** A checker used for single objects creates the constraints of a type once, when it is needed. */
	public void testSharedChecker() {
		DeleteChecker checker = new DeleteChecker();
		assertEquals(0, BaseConstraint._instances);
		assertSame(ExecutableState.EXECUTABLE, DeleteVetoDisabledRule.deletability(checker, new Obj(_base)));
		assertDisabled(BASE_VETO, DeleteVetoDisabledRule.deletability(checker, new Obj(_base).violating(BASE_VETO)));
		assertEquals(Optional.of(BASE_VETO), checker.findVeto(new Obj(_inheriting).violating(BASE_VETO)));
		assertEquals(1, BaseConstraint._instances);
	}

	/** The rule of the classic UI disables a command for a single object and a multiple selection. */
	public void testRule() {
		Obj violating = new Obj(_inheriting).violating(BASE_VETO);
		assertSame(ExecutableState.EXECUTABLE, state(new Obj(_base)));
		assertSame(ExecutableState.EXECUTABLE, state(null));
		assertSame(ExecutableState.EXECUTABLE, state("no object"));
		assertSame(ExecutableState.EXECUTABLE, state(List.of()));
		assertDisabled(BASE_VETO, state(violating));
		assertDisabled(BASE_VETO, state(List.of(violating)));
		assertDisabled(I18NConstants.ERROR_DELETE_REFUSED__OBJECT_REASON.fill(violating, BASE_VETO),
			state(List.of(new Obj(_base), violating)));
	}

	/** A failing constraint disables the command. */
	public void testRuleWithFailingConstraint() {
		assertDisabled(I18NConstants.ERROR_DELETE_CHECK_FAILED, state(new Obj(_base).failing()));
	}

	private static ExecutableState state(Object model) {
		return DeleteVetoDisabledRule.INSTANCE.isExecutable(null, model, null);
	}

	private static void assertDisabled(ResKey reason, ExecutableState state) {
		assertTrue("Got: " + state, state.isDisabled());
		assertEquals(reason, state.getI18NReasonKey());
	}

	private static void assertVeto(ResKey expected, Obj... objects) {
		DeleteChecker checker = new DeleteChecker(List.of(objects));
		assertEquals(Optional.ofNullable(expected), checker.findVeto());
		try {
			checker.checkAll();
		} catch (TopLogicException ex) {
			assertEquals(expected, ex.getErrorKey());
			return;
		}
		assertNull("Expected the deletion to be refused.", expected);
	}

	/** An object that can be set up to be refused. */
	private static class Obj extends TransientTLObjectImpl {

		private boolean _vetoing;

		boolean _failing;

		ResKey _violated;

		Obj(TLStructuredType type) {
			super(type, null);
		}

		Obj vetoing() {
			_vetoing = true;
			return this;
		}

		Obj failing() {
			_failing = true;
			return this;
		}

		Obj violating(ResKey constraint) {
			_violated = constraint;
			return this;
		}

		@Override
		public Optional<ResKey> tDeleteVeto() {
			return _vetoing ? Optional.of(OBJECT_VETO) : Optional.empty();
		}
	}

	/** Constraint refusing the objects violating {@link TestDeleteChecker#BASE_VETO}. */
	public static class BaseConstraint implements DeleteConstraint {

		static int _instances;

		/** Creates a {@link BaseConstraint}. */
		public BaseConstraint() {
			_instances++;
		}

		@Override
		public Optional<ResKey> getDeleteVeto(TLObject obj) {
			if (((Obj) obj)._failing) {
				throw new IllegalStateException("Failing constraint.");
			}
			return ((Obj) obj)._violated == BASE_VETO ? Optional.of(BASE_VETO) : Optional.empty();
		}
	}

	/** Constraint refusing the objects violating {@link TestDeleteChecker#SUB_VETO}. */
	public static class SubConstraint implements DeleteConstraint {
		@Override
		public Optional<ResKey> getDeleteVeto(TLObject obj) {
			return ((Obj) obj)._violated == SUB_VETO ? Optional.of(SUB_VETO) : Optional.empty();
		}
	}

	/**
	 * The test suite.
	 */
	public static Test suite() {
		return ModuleTestSetup
			.setupModule(ServiceTestSetup.createSetup(TestDeleteChecker.class, TypeIndex.Module.INSTANCE,
				AttributeSettings.Module.INSTANCE));
	}

}
