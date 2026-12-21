/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.providers;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.knowledge.wrap.person.TestPerson;
import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.base.services.CurrencySystem;
import com.top_logic.base.services.InitialRolesManager;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.xml.TagUtil;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.element.meta.form.EditContext;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.UpdateEvent;
import com.top_logic.knowledge.service.UpdateListener;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.Flavor;
import com.top_logic.layout.form.model.utility.MaskedValues;
import com.top_logic.layout.table.export.ComponentDownloadName;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.ModeSelector;
import com.top_logic.model.annotate.ui.ValueColor;
import com.top_logic.model.form.definition.FormVisibility;
import com.top_logic.model.search.constraint.DeleteConstraintByExpression;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.providers.ColorByExpression;
import com.top_logic.model.search.providers.DownloadNameByExpression;
import com.top_logic.model.search.providers.ExecutabilityByExpression;
import com.top_logic.model.search.providers.FilterByExpression;
import com.top_logic.model.search.providers.IconProviderByExpression;
import com.top_logic.model.search.providers.LabelByExpression;
import com.top_logic.model.search.providers.ListModelByExpression;
import com.top_logic.model.search.providers.ModeSelectorByExpression;
import com.top_logic.model.search.providers.ScriptedFilter;
import com.top_logic.model.search.ui.model.QueryValue;
import com.top_logic.model.search.ui.model.exec.ExpressionBuilder;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.Resources;

/**
 * Tests that the callers of a TL-Script that use it as a condition or a display react to the
 * {@link ReadDenied} signal: a condition takes its restrictive outcome, a text display shows the
 * {@link MaskedValues#placeholder()}, any other display shows no value.
 *
 * <p>
 * The fixture uses the model {@code TestTLScriptSecurity}: the user is the account of the
 * responsible employee of a project, so the user may read the project, but not its attribute
 * {@code Project#confidential}, which nobody but an administrator may read.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestReadDeniedCallers extends AbstractSearchExpressionTest {

	/** Reads the attribute of a project the user must not read. */
	private static final String CONFIDENTIAL = "$p.get(`TestTLScriptSecurity:Project#confidential`)";

	private KnowledgeBase _kb;

	private final Map<ObjectKey, KnowledgeItem> _toDelete = new HashMap<>();

	private final UpdateListener _creationListener = new UpdateListener() {
		@Override
		public void notifyUpdate(KnowledgeBase sender, UpdateEvent event) {
			_toDelete.putAll(event.getCreatedObjects());
			_toDelete.keySet().removeAll(event.getDeletedObjectKeys());
		}
	};

	/** Non-administrative user that may read {@link #_p}, but not its confidential attribute. */
	private Person _user;

	private TLObject _p;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_kb = kb();
		_kb.addUpdateListener(_creationListener);

		try (Transaction tx = beginTx()) {
			_user = TestPerson.createPerson("tlScriptReadDeniedUser");

			// The account of the responsible employee holds the role ProjectResponsible, which grants
			// read on the project.
			TLObject responsible = newSecObject("Employee");
			responsible.tUpdateByName("account", _user);

			_p = newSecObject("Project");
			_p.tUpdateByName("name", "p");
			_p.tUpdateByName("responsible", responsible);
			_p.tUpdateByName("confidential", "s1");

			tx.commit();
		}
	}

	@Override
	protected void tearDown() throws Exception {
		_kb.removeUpdateListener(_creationListener);
		try (Transaction tx = beginTx()) {
			KBUtils.deleteAllKI(_toDelete.values().iterator());
			tx.commit();
		}
		_toDelete.clear();
		_kb = null;
		super.tearDown();
	}

	@Override
	protected boolean checksSecurity() {
		return true;
	}

	private TLObject newSecObject(String className) {
		TLClass type = (TLClass) TLModelUtil.findType("TestTLScriptSecurity:" + className);
		return DynamicModelService.getFactoryFor("TestTLScriptSecurity").createObject(type);
	}

	private Transaction beginTx() {
		return _kb.beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE);
	}

	/**
	 * Precondition of all other tests: the script reads a value the user must not read.
	 */
	public void testFixtureDeniesRead() throws Exception {
		becomeUser(_user);
		assertReadDenied(() -> execute(search("p -> " + CONFIDENTIAL), _p));
	}

	public void testExecutabilityDeniedIsNotExecutable() throws Exception {
		becomeUser(_user);
		String decision = "p -> " + CONFIDENTIAL + " == null";

		ExecutableState hidden = executability(decision, false).isExecutable(null, _p, Map.of());
		assertFalse(hidden.isExecutable());
		assertTrue(hidden.isHidden());

		ExecutableState disabled = executability(decision, true).isExecutable(null, _p, Map.of());
		assertFalse(disabled.isExecutable());
		assertTrue(disabled.isDisabled());
		assertEquals(ReadDenied.INSTANCE.getErrorKey(), disabled.getI18NReasonKey());
	}

	public void testScriptedFilterDeniedRejects() throws Exception {
		becomeUser(_user);
		ScriptedFilter filter = create(ScriptedFilter.class, "predicate", "p -> " + CONFIDENTIAL + " == null");
		assertFalse(filter.accept(_p));
	}

	public void testFilterByExpressionDeniedRejects() throws Exception {
		becomeUser(_user);
		FilterByExpression filter =
			create(FilterByExpression.class, "predicate", "o -> p -> " + CONFIDENTIAL + " == null");
		assertFalse(filter.accept(_p, editContextWithoutOverlay()));
	}

	public void testModeSelectorDeniedHides() throws Exception {
		becomeUser(_user);
		ModeSelectorByExpression selector = create(ModeSelectorByExpression.class,
			ModeSelectorByExpression.Config.FUNCTION,
			"p -> if(" + CONFIDENTIAL + " == null, 'default', 'disabled')");
		TLStructuredTypePart name = _p.tType().getPart("name");
		assertEquals(FormVisibility.HIDDEN, selector.getMode(_p, name, true));
	}

	/**
	 * Tracing the dependencies of a mode selector stops at a denied read and keeps the reads traced
	 * before.
	 */
	public void testModeSelectorDeniedTraceKeepsEarlierReads() throws Exception {
		becomeUser(_user);
		ModeSelector selector = create(ModeSelectorByExpression.class,
			ModeSelectorByExpression.Config.FUNCTION,
			"p -> if($p.get(`TestTLScriptSecurity:Project#name`) == 'p' and " + CONFIDENTIAL
				+ " == null, 'default', 'disabled')");
		TLStructuredTypePart name = _p.tType().getPart("name");
		Set<TLStructuredTypePart> traced = new HashSet<>();
		selector.traceDependencies(_p, name, true, pointer -> traced.add(pointer.attribute()), null);
		// The access check itself may read further attributes (e.g. of the current person).
		assertTrue(traced.contains(name));
		assertFalse("The denied read is not traced.", traced.contains(_p.tType().getPart("confidential")));
	}

	/**
	 * A delete constraint is evaluated without security, so it sees the confidential value.
	 */
	public void testDeleteConstraintIsUnsecured() throws Exception {
		becomeUser(_user);
		DeleteConstraintByExpression<?> constraint =
			create(DeleteConstraintByExpression.class, "expr", "p -> " + CONFIDENTIAL + " != 's1'");
		assertTrue(constraint.getDeleteVeto(_p).isPresent());
	}

	public void testLabelByExpressionDeniedTooltipShowsPlaceholder() throws Exception {
		becomeUser(_user);
		LabelByExpression.Config<?> config = TypedConfiguration.newConfigItem(LabelByExpression.Config.class);
		TypedConfigUtil.setProperty(config, "label", parse("p -> " + CONFIDENTIAL));
		TypedConfigUtil.setProperty(config, "tooltip", parse("p -> " + CONFIDENTIAL));
		LabelByExpression provider = TypedConfigUtil.createInstance(config);

		assertEquals(TagUtil.encodeXML(MaskedValues.placeholder()), provider.getTooltip(_p));
		assertEquals("A label is computed without security.", "s1", provider.getLabel(_p));
	}

	/**
	 * The color of an object is computed without security like its label, so it sees the
	 * confidential value.
	 */
	public void testColorByExpressionIsUnsecured() throws Exception {
		becomeUser(_user);
		ColorByExpression provider = create(ColorByExpression.class, ColorByExpression.Config.COLOR,
			"p -> if(" + CONFIDENTIAL + " == 's1', 'category-3', null)");
		assertEquals(ValueColor.CATEGORY_3, provider.colorOf(_p));
	}

	/**
	 * The icon of an object is computed without security like its label, so it sees the
	 * confidential value.
	 */
	public void testIconByExpressionIsUnsecured() throws Exception {
		becomeUser(_user);
		IconProviderByExpression provider = create(IconProviderByExpression.class, "icon",
			"p -> if(" + CONFIDENTIAL + " == 's1', 'css:fas fa-car', null)");
		assertNotNull(provider.getIcon(_p, Flavor.DEFAULT));
	}

	/**
	 * A denied download name falls back to the default download name of an export without
	 * configured provider, not to the placeholder, which is no valid file name.
	 */
	public void testDownloadNameDeniedUsesDefaultName() throws Exception {
		becomeUser(_user);
		DownloadNameByExpression<?> provider =
			create(DownloadNameByExpression.class, "expr", "p -> " + CONFIDENTIAL);
		Resources resources = Resources.getInstance();
		assertEquals(resources.getString(ComponentDownloadName.INSTANCE.createDownloadName(null, _p)),
			resources.getString(provider.createDownloadName(null, _p)));
	}

	public void testListModelDeniedDoesNotSupportModel() throws Exception {
		becomeUser(_user);
		ListModelByExpression.Config<?> config = TypedConfiguration.newConfigItem(ListModelByExpression.Config.class);
		TypedConfigUtil.setProperty(config, ListModelByExpression.Config.ELEMENTS_NAME, parse("p -> list($p)"));
		TypedConfigUtil.setProperty(config, ListModelByExpression.Config.SUPPORTS_MODEL_NAME,
			parse("p -> " + CONFIDENTIAL + " == null"));
		ListModelByExpression<?> listModel = TypedConfigUtil.createInstance(config);
		assertFalse(listModel.supportsModel(_p, null));
	}

	/**
	 * The values compared by a {@link QueryValue} of the visual search drop a value the user must
	 * not read, like an implicit access to a collection, instead of failing the whole comparison
	 * for every candidate of the outer search.
	 */
	public void testQueryValueDropsDeniedValues() throws Exception {
		QueryValue value = TypedConfiguration.newConfigItem(QueryValue.class);
		value.setName("x");
		TypedConfigUtil.setProperty(value, QueryValue.PART, _p.tType().getPart("confidential"));
		SearchExpression values = value.visitRightHandSide(new ExpressionBuilder().getRightHandSideBuilder(), null);

		becomeUser(_user);
		assertEquals(set(), asSet(execute(values)));
	}

	private static ExecutabilityByExpression executability(String decision, boolean showDisabled)
			throws Exception {
		ExecutabilityByExpression.Config config =
			TypedConfiguration.newConfigItem(ExecutabilityByExpression.Config.class);
		TypedConfigUtil.setProperty(config, "decision", parse(decision));
		TypedConfigUtil.setProperty(config, "show-disabled", Boolean.valueOf(showDisabled));
		return TypedConfigUtil.createInstance(config);
	}

	/**
	 * Creates the instance of the given implementation class with a single script property.
	 */
	@SuppressWarnings({ "unchecked", "rawtypes" })
	private static <T> T create(Class<T> implementation, String property, String script) throws Exception {
		PolymorphicConfiguration<T> config =
			(PolymorphicConfiguration) TypedConfiguration.createConfigItemForImplementationClass((Class) implementation);
		Expr expr = parse(script);
		TypedConfigUtil.setProperty(config, property, expr);
		return TypedConfigUtil.createInstance(config);
	}

	/**
	 * An {@link EditContext} that has no overlay; the tested filter uses no other of its methods.
	 */
	private static EditContext editContextWithoutOverlay() {
		return (EditContext) Proxy.newProxyInstance(TestReadDeniedCallers.class.getClassLoader(),
			new Class<?>[] { EditContext.class }, (proxy, method, args) -> null);
	}

	public static Test suite() {
		return suite(TestReadDeniedCallers.class,
			AccessManager.Module.INSTANCE,
			TLSecurityDeviceManager.Module.INSTANCE,
			InitialRolesManager.Module.INSTANCE,
			SecurityConfigurationService.Module.INSTANCE,
			CurrencySystem.Module.INSTANCE);
	}

}
