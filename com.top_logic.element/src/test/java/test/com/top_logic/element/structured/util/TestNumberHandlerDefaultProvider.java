/*
 * SPDX-FileCopyrightText: 2010 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.structured.util;

import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.basic.AssertProtocol;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.ExpectedFailure;
import test.com.top_logic.basic.ExpectedFailureProtocol;
import test.com.top_logic.basic.TestFactory;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.CollectionUtil;
import com.top_logic.basic.Protocol;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.constraint.check.ConstraintChecker;
import com.top_logic.basic.exception.I18NFailure;
import com.top_logic.basic.time.CalendarUtil;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.structured.util.ContextAwareSequenceName;
import com.top_logic.element.structured.util.I18NConstants;
import com.top_logic.element.structured.util.NumberHandlerDefaultProvider.Config;
import com.top_logic.element.structured.util.NumberHandlerDefaultProvider;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.model.provider.DefaultProvider;

/**
 * Test case for {@link NumberHandlerDefaultProvider}
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
@SuppressWarnings("javadoc")
public class TestNumberHandlerDefaultProvider extends BasicTestCase {

	/**
	 * Test concurrent number generation on new number sequences.
	 */
	public void testConcurrent() throws InterruptedException {
		final KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		
		Config config = newConfig();
		config.setSequenceName("testConcurrent");
		config.setPattern("N-%DATE%-%NUMBER%");
		config.setNumberPattern("0000");
		config.setDatePattern("yyyy-MM-dd");
		DefaultProvider provider = getInstance(config);

		for (int n = 0; n < 4; n++) {
			// Sleep until the next full second starts to maximize clash probability.
			GregorianCalendar cal = new GregorianCalendar();
			int currentMilli = cal.get(Calendar.MILLISECOND);
			Thread.sleep(1000 - currentMilli);
			
			final int parallelTests = 2;
			final Set<Object> numbers = Collections.synchronizedSet(CollectionUtil.newSet(parallelTests));
			parallelTest(parallelTests, 15*1000, new ExecutionFactory() {
				@Override
				public Execution createExecution(final int id) {
					return new Execution() {
						@Override
						public void run() throws Exception {
							{
								Transaction tx = kb.beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE);
								numbers.add(provider.createDefault(null, null));
								
								// Simulate long running transaction.
								Thread.sleep(1000);
								tx.commit();
							}
						}
					};
				}
			});
			assertEquals("Not all tests generate different numbers", parallelTests, numbers.size());
		}
	}
	
	public void testBrokenConfiguration() {
		Config noNumberPattern = newConfig();

		// Missing %NUMBER%
		noNumberPattern.setPattern("%DATE%");

		noNumberPattern.setNumberPattern("#");
		noNumberPattern.setDatePattern("yyyy-MM-dd");
		try {
			expectFailure(noNumberPattern);
			fail("No number pattern");
		} catch (ExpectedFailure ex) {
			assertFailure((ResKey) I18NConstants.ERROR_NUMBER_HANDLER_NO_NUMBER_PATTERN, ex);
		}
	}

	private static void assertFailure(ResKey expected, ExpectedFailure ex) {
		ResKey error = ((I18NFailure) ex.getCause()).getErrorKey();
		if (!contains(expected, error)) {
			throw ex;
		}
	}

	private static boolean contains(ResKey expected, ResKey error) {
		if (error.plain() == expected) {
			return true;
		}
		for (Object arg : error.arguments()) {
			if (arg instanceof ResKey) {
				if (contains(expected, (ResKey) arg)) {
					return true;
				}
			}
		}
		return false;
	}

	private static void expectFailure(PolymorphicConfiguration<?> config) {
		getInstance(new ExpectedFailureProtocol(), config);
	}

	private static <T> T getInstance(PolymorphicConfiguration<T> config) {
		return getInstance(new AssertProtocol(), config);
	}

	private static <T> T getInstance(Protocol protocol, PolymorphicConfiguration<T> config) {
		config.check(protocol);
		ConstraintChecker checker = new ConstraintChecker();
		checker.check(protocol, config);
		protocol.checkErrors();

		T result = new DefaultInstantiationContext(protocol).getInstance(config);
		protocol.checkErrors();
		return result;
	}

	public void testDefaultConfig() throws Exception {
		Config config = newConfig();

		DefaultProvider provider = getInstance(config);
		assertEquals("1", provider.createDefault(null, null));
		assertEquals("2", provider.createDefault("ABC", null));
	}

	public void testContextSensitive() throws Exception {
		Config config = newConfig();
		config.setDynamicSequenceName(
			TypedConfiguration.createConfigItemForImplementationClass(ContextAwareSequenceName.class));
		
		DefaultProvider provider = getInstance(config);
		assertEquals("1", provider.createDefault("A", null));
		assertEquals("2", provider.createDefault("A", null));
		
		assertEquals("1", provider.createDefault("B", null));
		assertEquals("2", provider.createDefault("B", null));
	}
	
	public void testGeneratePlainNumber() {
		Config config = newConfig();
		config.setPattern("%NUMBER%");
		config.setNumberPattern("0000");

		DefaultProvider provider = getInstance(config);
	    assertEquals("0001", provider.createDefault(null, null));
        assertEquals("0002", provider.createDefault("ABC", null));
	}

	public void testGenerateDateNumber() throws Exception {
		Config config = newConfig();
		config.setPattern("%DATE%/%NUMBER%");
		config.setNumberPattern("0000");
		config.setDatePattern("yyyy-MM-dd");

		DefaultProvider provider = getInstance(config);
		String datePart = CalendarUtil.newSimpleDateFormat(config.getDatePattern()).format(new Date());
        // date/number handler
        assertEquals(datePart + "/0001", provider.createDefault(null, null));
        assertEquals(datePart + "/0002", provider.createDefault("ABC", null));
	}

	public void testGenerateContextNumber() throws Exception {
		Config config = newConfig();
		config.setPattern("%OBJECT%/%DATE%/%NUMBER%");
		config.setNumberPattern("100000");
		config.setDatePattern("yyyy-MM-dd");
		config.setDynamicSequenceName(
			TypedConfiguration.createConfigItemForImplementationClass(ContextAwareSequenceName.class));

		DefaultProvider provider = getInstance(config);
		String datePart = CalendarUtil.newSimpleDateFormat(config.getDatePattern()).format(new Date());
		assertEquals("ABC/" + datePart + "/100001", provider.createDefault("ABC", null));
		assertEquals("ABC/" + datePart + "/100002", provider.createDefault("ABC", null));
        
		assertEquals("DEF/" + datePart + "/100001", provider.createDefault("DEF", null));
		assertEquals("DEF/" + datePart + "/100002", provider.createDefault("DEF", null));
	}
	
	private Config newConfig() {
		Config result = TypedConfiguration.newConfigItem(Config.class);
		result.setSequenceName("test");
		return result;
	}

	/**
	 * Suite of tests.
	 */
    public static Test suite () {
		TestFactory factory = ServiceTestSetup.createStarterFactory(LabelProviderService.Module.INSTANCE);
		return KBSetup.getKBTest(TestNumberHandlerDefaultProvider.class, factory);
    }
}
