/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.services.jms.script;

import java.io.StringReader;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.model.TLModel;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.expr.parser.SearchExpressionParser;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.services.jms.JMSService;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * Test of the TL-Script functions that send and receive messages, without a running
 * {@link JMSService}.
 */
@SuppressWarnings("javadoc")
public class TestJMSFunctions extends BasicTestCase {

	public void testServiceNotStarted() throws Exception {
		assertFalse(JMSService.Module.INSTANCE.isActive());
		assertNotStarted("jmsSend('queue', 'message')");
		assertNotStarted("jmsSend(connection: 'queue', message: null)");
		assertNotStarted("jmsReceive('queue')");
		assertNotStarted("jmsReceive(connection: null)");
	}

	private static void assertNotStarted(String script) throws Exception {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		TLModel model = ModelService.getApplicationModel();
		QueryExecutor executor = QueryExecutor.compile(kb, model,
			SearchBuilder.toSearchExpression(model, new SearchExpressionParser(new StringReader(script)).expr()));
		try {
			executor.execute();
			fail("The service is not started.");
		} catch (TopLogicException ex) {
			assertEquals(I18NConstants.ERROR_JMS_SERVICE_NOT_STARTED__EXPR, ex.getErrorKey().plain());
		}
	}

	public static Test suite() {
		return KBSetup.getSingleKBTest(TestJMSFunctions.class,
			ServiceTestSetup.createStarterFactoryForModules(SearchBuilder.Module.INSTANCE,
				ModelService.Module.INSTANCE));
	}

}
