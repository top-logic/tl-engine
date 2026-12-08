/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.chat.backend.AttachmentPolicy;
import com.top_logic.ai.chat.backend.BackendFeatures;
import com.top_logic.ai.chat.layout.ScriptedBackend;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.model.ModelService;

/**
 * Test of {@link ChatService#featuresFor(TLStructuredType)}: what an empty chat
 * about a subject of a type offers.
 */
public class TestChatServiceBackends extends BasicTestCase {

	private static final BackendFeatures ATTACHMENTS_ONLY =
		new BackendFeatures(false, false, false, false, false, false, AttachmentPolicy.MODEL_READABLE, false);

	private static final String CLAIMED_TYPE = "tl.ai.execution:AgentSession";

	private static final String UNCLAIMED_TYPE = "tl.accounts:Person";

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		ScriptedBackend.install(subject -> null,
			subjectType -> subjectType.equals(type(CLAIMED_TYPE)) ? ATTACHMENTS_ONLY : null);
	}

	@Override
	protected void tearDown() throws Exception {
		ScriptedBackend.reset();
		super.tearDown();
	}

	/** The features of a type a resolver answers are the ones the resolver names. */
	public void testResolverAnswersItsType() {
		assertEquals(ATTACHMENTS_ONLY, ChatService.featuresFor(type(CLAIMED_TYPE)));
	}

	/** A type no resolver answers offers what the framework's own agent offers. */
	public void testUnclaimedTypeIsAnsweredInternally() {
		assertEquals(ChatService.internalFeatures(), ChatService.featuresFor(type(UNCLAIMED_TYPE)));
	}

	/** A conversation about nothing offers what the framework's own agent offers. */
	public void testNoTypeIsAnsweredInternally() {
		assertEquals(ChatService.internalFeatures(), ChatService.featuresFor(null));
	}

	private static TLStructuredType type(String name) {
		return (TLStructuredType) TLModelUtil.findType(name);
	}

	/** The suite, on the model and the resolver configuration of this module's tests. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestChatServiceBackends.class),
				ModelService.Module.INSTANCE,
				ChatService.Module.INSTANCE));
	}
}
