/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.admin;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.base.office.excel.handler.POITypeProvider;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.misc.DescendingConfigurationItemVisitor;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.scripting.recorder.ref.ModelResolver;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.element.TreeTableElement;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLNamedPart;
import com.top_logic.model.TLType;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.table.Row;
import com.top_logic.table.RowHierarchy;
import com.top_logic.util.TLCollator;
import com.top_logic.util.model.ModelService;

/**
 * Tests the tree of the types in the view of the effective access: it holds the modules of the
 * model with their classes, each at one place, and all its rows can be enumerated, as the table
 * does when a row is selected.
 */
public class TestEffectiveAccessTypes extends BasicTestCase {

	private static final String VIEW = "admin/access-control/effective-access.view.xml";

	/** Channel holding the selected module or class. */
	private static final String SELECTION = "selection";

	/** The class whose instances are the modules, itself a node of the tree. */
	private static final String MODULE_CLASS = "tl.model:TLModule";

	/** Depth of the classes: the modules are at the top level. */
	private static final int CLASS_DEPTH = 1;

	/** Seconds to wait for a tree of some hundred rows. */
	private static final int TIME_LIMIT = 30;

	private DefaultViewChannel _selection;

	private TableViewControl<?> _table;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		ViewContext context = new DefaultViewContext(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")));
		_selection = new DefaultViewChannel(SELECTION);
		context.registerChannel(SELECTION, _selection);

		DefaultInstantiationContext instantiation = new DefaultInstantiationContext(TestEffectiveAccessTypes.class);
		TreeTableElement element = (TreeTableElement) instantiation
			.getInstance(treeConfig(ViewLoader.loadConfig(ViewLoader.fullPath(VIEW))));
		instantiation.checkErrors();
		_table = (TableViewControl<?>) element.createControl(context);
		_table.attach();
	}

	@Override
	protected void tearDown() throws Exception {
		_table.cleanupTree();
		_table = null;
		_selection = null;
		super.tearDown();
	}

	/** No node is below a class: the tree ends there. */
	public void testClassesAreLeaves() {
		RowHierarchy<?> hierarchy = _table.getView().hierarchy();
		assertClassesAreLeaves(hierarchy, _table.getView().rows(0, _table.getView().rowCount()));
	}

	private static <R> void assertClassesAreLeaves(RowHierarchy<R> hierarchy, List<? extends Row<?>> modules) {
		for (Row<?> module : modules) {
			assertTrue(String.valueOf(module.data()), module.data() instanceof TLModule);
			@SuppressWarnings("unchecked")
			List<Row<R>> classes = hierarchy.children((Row<R>) module);
			for (Row<R> type : classes) {
				assertTrue(String.valueOf(type.data()), type.data() instanceof TLClass);
				assertEquals("Nodes below " + type.data(), List.of(), hierarchy.children(type));
			}
		}
	}

	/** The top-level nodes are all modules, sorted by name in the language of the user and closed. */
	public void testModules() {
		List<String> expected = new ArrayList<>(names(ModelService.getApplicationModel().getModules()));
		expected.sort(new TLCollator());
		assertEquals(expected, names(data(_table.getView().rows(0, _table.getView().rowCount()))));
	}

	/** With a selected class, each class is one row below its module. */
	public void testSelectedClass() throws Exception {
		assertRowsWithSelection(TLModelUtil.findType(MODULE_CLASS).getModule().getType("TLClass"));
	}

	/** The class of the modules is a class as any other. */
	public void testSelectedModuleClass() throws Exception {
		assertRowsWithSelection(TLModelUtil.findType(MODULE_CLASS));
	}

	private void assertRowsWithSelection(TLType selected) throws Exception {
		List<Row<?>> rows = new ArrayList<>(withTimeLimit(() -> {
			_selection.set(selected);
			return _table.getView().allRows();
		}));

		assertEquals(List.of(selected),
			data(rows.stream().filter(row -> _table.getSelectedKeys().contains(row.key())).toList()));

		List<Object> expected = new ArrayList<>();
		for (TLModule module : ModelService.getApplicationModel().getModules()) {
			expected.add(module);
			expected.addAll(module.getClasses());
		}
		assertEquals("Each module and class has one row.", expected.size(), rows.size());
		assertEquals(toSet(expected), toSet(data(rows)));

		TLModule module = null;
		for (Row<?> row : rows) {
			if (row.data() instanceof TLModule current) {
				module = current;
				assertEquals(0, row.depth());
			} else {
				assertSame(module, ((TLClass) row.data()).getModule());
				assertEquals(CLASS_DEPTH, row.depth());
				assertFalse("Not a leaf: " + row.data(), row.expandable());
			}
		}
	}

	/**
	 * Fails if the job does not end in time. The thread is a daemon, so that an endless job does not
	 * keep the test run alive.
	 */
	private static <T> T withTimeLimit(Callable<T> job) throws Exception {
		ExecutorService thread = Executors.newSingleThreadExecutor(runnable -> {
			Thread result = new Thread(runnable, TestEffectiveAccessTypes.class.getSimpleName());
			result.setDaemon(true);
			return result;
		});
		try {
			return thread.submit(() -> ThreadContext.inSystemContext(TestEffectiveAccessTypes.class, job::call))
				.get(TIME_LIMIT, TimeUnit.SECONDS);
		} catch (TimeoutException ex) {
			throw fail("The rows of the tree are not enumerated within " + TIME_LIMIT + " seconds.", ex);
		} finally {
			thread.shutdownNow();
		}
	}

	private static List<Object> data(List<? extends Row<?>> rows) {
		List<Object> result = new ArrayList<>();
		for (Row<?> row : rows) {
			result.add(row.data());
		}
		return result;
	}

	private static List<String> names(Collection<?> parts) {
		return parts.stream().map(part -> ((TLNamedPart) part).getName()).toList();
	}

	/** The configuration of the only tree table in the given view. */
	private static TreeTableElement.Config treeConfig(ConfigurationItem view) {
		List<TreeTableElement.Config> result = new ArrayList<>();
		new DescendingConfigurationItemVisitor() {
			@Override
			protected void handleProperties(ConfigurationItem config) {
				if (config instanceof TreeTableElement.Config tree) {
					result.add(tree);
				}
				super.handleProperties(config);
			}

			@Override
			protected void handlePlainProperty(ConfigurationItem config, PropertyDescriptor property) {
				// Holds no tree table.
			}

			void visit() {
				handleProperties(view);
			}
		}.visit();
		assertEquals(1, result.size());
		return result.get(0);
	}

	/** Suite with the persistent model, which is the content of the tree. */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestEffectiveAccessTypes.class,
			ServiceTestSetup.createStarterFactoryForModules(
				TypeIndex.Module.INSTANCE, SearchBuilder.Module.INSTANCE, ModelService.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE, FieldControlService.Module.INSTANCE,
				LabelProviderService.Module.INSTANCE, ModelResolver.Module.INSTANCE, POITypeProvider.Module.INSTANCE));
	}

}
