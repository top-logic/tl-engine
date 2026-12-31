/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.xio.importer.expr;

import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.ModuleLicenceTestSetup;
import test.com.top_logic.basic.AssertProtocol;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.FileManager;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.thread.DryRun;
import com.top_logic.basic.thread.ThreadLocalBinding;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.model.TLModel;
import com.top_logic.model.annotate.util.AttributeSettings;
import com.top_logic.model.impl.TLModelImpl;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.model.search.expr.FunctionCall;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.SearchExpressionFactory;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.expr.config.operations.ScriptFunction;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.search.readonly.SideEffects;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.CompatibilityService;

/**
 * Test for the effect that {@link ParseXml} declares: it writes to the database only.
 */
public class TestParseXml extends TestCase {

	private static final String NAME = "parseTestXml";

	/** An input that {@link ParseXml} refuses, which shows that it was called. */
	private static final String NO_BINARY = "no binary data";

	/**
	 * The import writes, but only to the database.
	 */
	public void testEffect() {
		assertEquals(NAME, SideEffects.firstEffect(parseXml()));
		assertNull(SideEffects.outsideKnowledgeBase(parseXml()));
	}

	/**
	 * A dry run executes the import.
	 */
	public void testExecutedInDryRun() {
		QueryExecutor script = QueryExecutor.interpret(null, coreModel(), parseXml());
		DryRun dryRun = new DryRun();
		try (ThreadLocalBinding<DryRun>.Handle handle = DryRun.bind(dryRun)) {
			script.execute();
			fail("The import must be called and refuse its input.");
		} catch (TopLogicException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(NO_BINARY));
		}
		assertEquals(List.of(), dryRun.getSkippedCalls());
	}

	private static SearchExpression parseXml() {
		SearchExpression[] arguments = {
			SearchExpressionFactory.literal(NO_BINARY),
			SearchExpressionFactory.literal(null),
			SearchExpressionFactory.literal(Boolean.TRUE),
			SearchExpressionFactory.literal(Boolean.FALSE),
		};
		return new FunctionCall(function(), arguments, true);
	}

	private static ScriptFunction function() {
		ParseXml.Config<?> config = TypedConfiguration.newConfigItem(ParseXml.Config.class);
		config.update(config.descriptor().getProperty(ParseXml.Config.NAME_ATTRIBUTE), NAME);
		ParseXml resolver =
			(ParseXml) SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config);
		return resolver.getFunction(NAME);
	}

	private static TLModel coreModel() {
		TLModel model = new TLModelImpl();
		DynamicModelService.extendModel(new AssertProtocol(), model, TransientObjectFactory.INSTANCE,
			FileManager.getInstance().getData("/WEB-INF/model/tl.core.model.xml"));
		return model;
	}

	/**
	 * The test suite.
	 */
	public static Test suite() {
		return ModuleLicenceTestSetup
			.setupModule(ServiceTestSetup.createSetup(TestParseXml.class, SearchBuilder.Module.INSTANCE,
				CompatibilityService.Module.INSTANCE, AttributeSettings.Module.INSTANCE));
	}

}
