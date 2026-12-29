/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.feedback;

import java.util.Locale;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.credential.NamedSecretSource;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.util.ResKey;
import com.top_logic.tracker.TrackerService;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * Test of {@link FeedbackService} and of the {@link FeedbackCondition}.
 */
@SuppressWarnings("javadoc")
public class TestFeedbackService extends TestCase {

	/** Name of the secret; the default secret store reads it from the system property. */
	static final String SECRET_NAME = "tl_feedback_token";

	private static final String TOKEN = "s3cr3t-token";

	private static final String URL = "https://issues.test/";

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		FeedbackTrackerType.reset();
		System.setProperty(SECRET_NAME, TOKEN);
	}

	@Override
	protected void tearDown() throws Exception {
		System.clearProperty(SECRET_NAME);
		super.tearDown();
	}

	/** The service the module configures, without any variable set. */
	public void testNothingConfigured() {
		assertEquals(I18NConstants.NO_TRACKER, FeedbackService.getInstance().problem());
		assertEquals(I18NConstants.NO_TRACKER, new FeedbackCondition().offered());
	}

	public void testCompleteSettings() {
		FeedbackService service = service(FeedbackTrackerType.NAME, URL, FeedbackTrackerType.PLACE, "");
		assertNull(service.problem());
		assertEquals(FeedbackTrackerType.PLACE, service.issues().name());
		assertEquals("memory: app\n" + URL, service.target());
	}

	public void testUnknownType() {
		assertProblem("other", service("other", URL, FeedbackTrackerType.PLACE, ""));
	}

	public void testMissingUrl() {
		assertProblem("URL", service(FeedbackTrackerType.NAME, "", FeedbackTrackerType.PLACE, ""));
	}

	public void testMissingPlace() {
		assertProblem("tl_feedback_place", service(FeedbackTrackerType.NAME, URL, " ", ""));
	}

	/** A secret provided later takes effect at once. */
	public void testMissingToken() {
		System.clearProperty(SECRET_NAME);
		FeedbackService service = service(FeedbackTrackerType.NAME, URL, FeedbackTrackerType.PLACE, "");
		assertProblem(SECRET_NAME, service);

		System.setProperty(SECRET_NAME, TOKEN);
		assertNull(service.problem());
	}

	public void testMissingUser() {
		assertProblem("tl_feedback_user",
			service(FeedbackTrackerType.NAME_WITH_USER, URL, FeedbackTrackerType.PLACE, ""));
		assertNull(service(FeedbackTrackerType.NAME_WITH_USER, URL, FeedbackTrackerType.PLACE, "reporter").problem());

		System.setProperty(SECRET_NAME, "reporter:" + TOKEN);
		assertNull("The token names the user.",
			service(FeedbackTrackerType.NAME_WITH_USER, URL, FeedbackTrackerType.PLACE, "").problem());
	}

	private static void assertProblem(String expected, FeedbackService service) {
		ResKey problem = service.problem();
		assertNotNull(problem);
		String text = Resources.getInstance(Locale.ENGLISH).getString(problem);
		assertTrue(text, text.contains("incomplete") && text.contains(expected));
		assertFalse(text, text.contains(TOKEN));
		try {
			service.issues();
			fail("There are no issues without complete settings.");
		} catch (TopLogicException ex) {
			assertEquals(problem, ex.getErrorKey());
		}
	}

	static FeedbackService service(String tracker, String url, String place, String user) {
		FeedbackService.Config<?> config = TypedConfiguration.newConfigItem(FeedbackService.Config.class);
		setImplementation(config);
		set(config, FeedbackService.Config.TRACKER, tracker);
		set(config, FeedbackService.Config.URL, url);
		set(config, FeedbackService.Config.PLACE, place);
		set(config, FeedbackService.Config.USER, user);
		NamedSecretSource.Config token = TypedConfiguration.newConfigItem(NamedSecretSource.Config.class);
		token.setName(SECRET_NAME);
		set(config, FeedbackService.Config.TOKEN, token);
		return (FeedbackService) TypedConfigUtil.createInstance(config);
	}

	@SuppressWarnings({ "unchecked", "rawtypes" })
	private static void setImplementation(FeedbackService.Config config) {
		config.setImplementationClass(FeedbackService.class);
	}

	private static void set(FeedbackService.Config<?> config, String property, Object value) {
		config.update(config.descriptor().getProperty(property), value);
	}

	public static Test suite() {
		return ModuleTestSetup.setupModule(ServiceTestSetup.createSetup(new TestSuite(TestFeedbackService.class),
			SecretStoreService.Module.INSTANCE, TrackerService.Module.INSTANCE, FeedbackService.Module.INSTANCE));
	}

}
