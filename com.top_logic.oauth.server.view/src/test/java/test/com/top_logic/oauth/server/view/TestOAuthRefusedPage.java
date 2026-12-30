/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.oauth.server.view;

import java.util.List;

import junit.framework.TestCase;

import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.oauth.server.AuthorizationRefusal;
import com.top_logic.oauth.server.I18NConstants;
import com.top_logic.oauth.server.view.OAuthRefusedPage;

/**
 * Tests of {@link OAuthRefusedPage}: the texts name the reason and the detail of the query
 * parameters, and are general ones for parameters that are missing or make no sense.
 */
public class TestOAuthRefusedPage extends TestCase {

	private static final String CLIENT = "client";

	/** The message names the detail of a known reason. */
	public void testKnownReason() {
		InputValues inputs = inputs(AuthorizationRefusal.UNKNOWN_CLIENT.name(), CLIENT);
		assertEquals(I18NConstants.REFUSAL_UNKNOWN_CLIENT__CLIENT.fill(CLIENT), OAuthRefusedPage.message(inputs));
		assertEquals(I18NConstants.REFUSAL_HINT_RETRY, OAuthRefusedPage.hint(inputs));

		InputValues insecure = inputs(AuthorizationRefusal.INSECURE_CONNECTION.name(), "http://ai:8080/app");
		assertEquals(I18NConstants.REFUSAL_HINT_INSECURE_CONNECTION__LOCAL_URL.fill("http://localhost:8080/app"),
			OAuthRefusedPage.hint(insecure));
	}

	/** Without a known reason, the page shows the general texts. */
	public void testUnknownReason() {
		for (InputValues inputs : List.of(inputs("garbled", CLIENT), inputs(null, null),
			inputs(AuthorizationRefusal.UNKNOWN_CLIENT.name(), null), InputValues.NONE)) {
			assertEquals(I18NConstants.REFUSAL_UNKNOWN_REASON, OAuthRefusedPage.message(inputs));
			assertEquals(I18NConstants.REFUSAL_HINT_RETRY, OAuthRefusedPage.hint(inputs));
		}
	}

	private static InputValues inputs(String reason, String detail) {
		return InputValues.of(List.of(OAuthRefusedPage.REASON, OAuthRefusedPage.DETAIL), reason, detail);
	}

}
