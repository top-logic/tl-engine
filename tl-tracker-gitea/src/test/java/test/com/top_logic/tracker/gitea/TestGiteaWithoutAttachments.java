/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.tracker.gitea;

import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.tracker.TrackerContainerSetup;
import test.com.top_logic.tracker.TrackerTestCase;

import com.top_logic.tracker.AttachmentException.Reason;
import com.top_logic.tracker.IssueTracker;
import com.top_logic.tracker.gitea.GiteaProviderType;

/**
 * Test of a Gitea whose attachments are switched off.
 */
@SuppressWarnings("javadoc")
public class TestGiteaWithoutAttachments extends TrackerTestCase {

	private static GiteaContainer _gitea;

	public void testNotSupported() throws Exception {
		IssueTracker tracker = provider(GiteaProviderType.NAME, _gitea.url(), null,
			_gitea.accessToken(GiteaContainer.ADMIN, GiteaContainer.SCOPES)).tracker(_gitea.createRepository("app"));
		assertFalse(tracker.acceptsAttachments());
		int number = tracker.create("With files", "", List.of()).number();
		assertAttachmentRefused(Reason.NOT_SUPPORTED, tracker, number, file("log.txt", "x"));
	}

	public static Test suite() {
		return TrackerContainerSetup.suite(TestGiteaWithoutAttachments.class,
			() -> _gitea = GiteaContainer.run(Map.of("GITEA__attachment__ENABLED", "false")));
	}

}
