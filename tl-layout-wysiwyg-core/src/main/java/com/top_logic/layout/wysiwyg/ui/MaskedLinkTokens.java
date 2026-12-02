/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.wysiwyg.ui;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

import org.jsoup.nodes.Document;

import com.top_logic.basic.annotation.FrameworkInternal;
import com.top_logic.basic.encryption.SecureRandomService;

/**
 * The tokens of an editor for the object links that it sends masked to its client, see
 * {@link TLObjectLinkUtil#maskLinks(String, Function)}.
 *
 * <p>
 * The placeholder of a masked link holds a token. A text that comes back from the client gets
 * back the link of each token it holds, see {@link TLObjectLinkUtil#restoreLinks(String, Function)},
 * so that saving keeps each hidden link that the user did not delete.
 * </p>
 *
 * <p>
 * A token is a random value that no other editor hands out and that cannot be guessed, so that a
 * placeholder copied from another editor brings in nothing. A link keeps its token when the text is
 * sent again, so that the text of the client stays valid. Two equal links within one text get
 * tokens of their own, so that the client cannot tell that they name the same object. A link of
 * markup inserted at the cursor gets a fresh token, see {@link #maskInserted(String)}.
 * </p>
 *
 * <p>
 * The editor decides for which object its tokens are valid: it calls {@link #forget()} when it
 * shows the text of another object, so that a token of the former text brings in nothing.
 * </p>
 */
@FrameworkInternal
public class MaskedLinkTokens {

	/**
	 * The markup of each object link the client received masked, by the token of its placeholder.
	 */
	private final Map<String, String> _links = new HashMap<>();

	/**
	 * The tokens of {@link #_links} by the occurrence and the markup of the link.
	 */
	private final Map<String, String> _tokens = new HashMap<>();

	/**
	 * The given HTML of a stored text with each link to an object that the current user may not
	 * discover replaced by a placeholder with a token.
	 *
	 * @see TLObjectLinkUtil#maskLinks(String, Function)
	 */
	public String mask(String html) {
		return TLObjectLinkUtil.maskLinks(html, occurrenceTokens());
	}

	/**
	 * Replaces each link of the given parsed text to an object that the current user may not
	 * discover by a placeholder with a token.
	 *
	 * @param source
	 *        The text from which the document was parsed with tracked source positions,
	 *        <code>null</code> if there is none.
	 *
	 * @see TLObjectLinkUtil#maskLinks(Document, String, Function)
	 */
	public void mask(Document document, String source) {
		TLObjectLinkUtil.maskLinks(document, source, occurrenceTokens());
	}

	/**
	 * The given markup to insert at the cursor with each link to an object that the current user
	 * may not discover replaced by a placeholder with a fresh token, equal to no token of a link
	 * the text holds already.
	 */
	public String maskInserted(String html) {
		return TLObjectLinkUtil.maskLinks(html, this::newToken);
	}

	/**
	 * The given HTML of the client with the link of each token put back.
	 *
	 * @see TLObjectLinkUtil#restoreLinks(String, Function)
	 */
	public String restore(String html) {
		return TLObjectLinkUtil.restoreLinks(html, _links::get);
	}

	/**
	 * Puts back the link of each token in the given parsed text of the client.
	 *
	 * @see TLObjectLinkUtil#restoreLinks(Document, Function)
	 */
	public void restore(Document document) {
		TLObjectLinkUtil.restoreLinks(document, _links::get);
	}

	/**
	 * Forgets all tokens: a placeholder that holds one of them brings in no link from now on.
	 */
	public void forget() {
		_links.clear();
		_tokens.clear();
	}

	/**
	 * The token of each masked link of one text: the same link in the same place gets the same
	 * token each time the text is masked.
	 */
	private Function<String, String> occurrenceTokens() {
		Map<String, Integer> occurrences = new HashMap<>();
		return link -> token(link, occurrences.merge(link, 1, Integer::sum));
	}

	private String token(String link, int occurrence) {
		return _tokens.computeIfAbsent(occurrence + ":" + link, key -> newToken(link));
	}

	/**
	 * A token that names the given masked link and no other.
	 */
	private String newToken(String link) {
		String token = SecureRandomService.getInstance().getRandomString();
		_links.put(token, link);
		return token;
	}

}
