/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.environment;

import java.util.List;

import com.top_logic.basic.config.CommaSeparatedStrings;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.FormattedDefault;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.config.container.ConfigPart;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.layout.form.values.edit.annotation.Advanced;

/**
 * What an agent may remember about the accounts of this installation.
 *
 * <p>
 * A memory is written only with the user's agreement in the very turn it is written - see
 * {@code MemoryConsent} - and the newest of them are read back into the environment block of every
 * following conversation. This section is where an administrator switches the whole feature off,
 * caps how much of it reaches a model, and adjusts the words the agreement check looks for.
 * </p>
 *
 * @see UserMemorySettings
 * @see UserMemories
 */
@TagName("user-memory")
@DisplayOrder({
	UserMemoryConfig.ENABLED,
	UserMemoryConfig.MAX_LOADED,
	UserMemoryConfig.MAX_LENGTH,
	UserMemoryConfig.REQUEST_WORDS,
	UserMemoryConfig.AFFIRMATIVE_WORDS,
	UserMemoryConfig.NEGATIVE_WORDS,
})
public interface UserMemoryConfig extends ConfigPart {

	/** Configuration property name for {@link #getEnabled()}. */
	String ENABLED = "enabled";

	/** Configuration property name for {@link #getMaxLoaded()}. */
	String MAX_LOADED = "max-loaded";

	/** Configuration property name for {@link #getMaxLength()}. */
	String MAX_LENGTH = "max-length";

	/** Configuration property name for {@link #getRequestWords()}. */
	String REQUEST_WORDS = "request-words";

	/** Configuration property name for {@link #getAffirmativeWords()}. */
	String AFFIRMATIVE_WORDS = "affirmative-words";

	/** Configuration property name for {@link #getNegativeWords()}. */
	String NEGATIVE_WORDS = "negative-words";

	/**
	 * Whether this installation keeps memories about its users at all.
	 *
	 * <p>
	 * Switched off, the {@code remember} and {@code recall} tools are not offered to any agent and
	 * refuse a call that reaches them anyway, and no memory is rendered into any environment block.
	 * Existing memories are kept - this is a switch about what is written and sent, not about what
	 * is stored - so switching it back on restores them.
	 * </p>
	 *
	 * @see #ENABLED
	 */
	@Name(ENABLED)
	@Label("Enabled")
	@BooleanDefault(true)
	boolean getEnabled();

	/**
	 * How many of the newest memories of a user the agent gets at the start of a conversation.
	 *
	 * <p>
	 * They are sent with every request of the conversation, so they cost tokens in every turn. An
	 * older memory stays stored, and the agent can still look it up.
	 * </p>
	 *
	 * @implNote The memories are read into the environment block; what does not fit is found with
	 *           the tool {@code recall}.
	 *
	 * @see #MAX_LOADED
	 */
	@Name(MAX_LOADED)
	@Label("Memories per conversation")
	@Advanced
	@IntDefault(20)
	int getMaxLoaded();

	/**
	 * How long the text of one memory may be, in characters.
	 *
	 * <p>
	 * A memory is a sentence about the user, not a document. The agent cannot store a longer
	 * text: it is told the limit and can shorten the text.
	 * </p>
	 *
	 * @see #MAX_LENGTH
	 */
	@Name(MAX_LENGTH)
	@Label("Maximum length of a memory")
	@Advanced
	@IntDefault(500)
	int getMaxLength();

	/**
	 * The words by which a message of a user is recognized as a request to remember something,
	 * for example "remember" or "merk dir".
	 *
	 * <p>
	 * An agent may store a memory only in a turn in which the user wanted it: the own message of
	 * the user contains one of these words, or the user agreed to a question of the agent whether
	 * it shall remember something. The words are compared with what the user typed. Upper and
	 * lower case and accents make no difference, and only whole words count: "merken" is not
	 * found in "anmerkenswert". After a message in another wording nothing is stored. The list
	 * holds English and German words; an installation whose users write a further language adds
	 * the words of this language.
	 * </p>
	 *
	 * @see #REQUEST_WORDS
	 */
	@Name(REQUEST_WORDS)
	@Label("Words for a request")
	@Advanced
	@Format(CommaSeparatedStrings.class)
	@FormattedDefault("remember,memorize,memorise,keep in mind,note that,make a note,"
		+ "don't forget,do not forget,save that,merk dir,merke dir,merk es dir,merken,"
		+ "gemerkt,behalte,behalten,speichere,speicher dir,notiere,vergiss nicht,denk dran,"
		+ "denke daran")
	List<String> getRequestWords();

	/**
	 * The words by which an answer of a user is recognized as an agreement, for example "yes" or
	 * "ja".
	 *
	 * <p>
	 * They count only in the answer to a question of the agent whether it shall remember
	 * something: a "yes" to another question allows nothing. They are compared like the
	 * {@link #getRequestWords() words for a request}. After an answer in another wording nothing
	 * is stored. An installation whose users write a further language adds the words of this
	 * language.
	 * </p>
	 *
	 * @see #AFFIRMATIVE_WORDS
	 */
	@Name(AFFIRMATIVE_WORDS)
	@Label("Words for an agreement")
	@Advanced
	@Format(CommaSeparatedStrings.class)
	@FormattedDefault("yes,yep,yeah,sure,ok,okay,please do,go ahead,agreed,agree,do it,"
		+ "ja,jau,klar,gerne,gern,sicher,einverstanden,mach das,mache das,bitte,"
		+ "in ordnung,passt")
	List<String> getAffirmativeWords();

	/**
	 * The words by which an answer of a user is recognized as a refusal, for example "no" or
	 * "nein".
	 *
	 * <p>
	 * A word for a refusal wins over a {@link #getAffirmativeWords() word for an agreement}: after
	 * an answer that contains one nothing is stored, also when the answer contains a word for an
	 * agreement, as in "no, that is fine". They are compared like the
	 * {@link #getRequestWords() words for a request}. An installation whose users write a further
	 * language adds the words of this language.
	 * </p>
	 *
	 * @see #NEGATIVE_WORDS
	 */
	@Name(NEGATIVE_WORDS)
	@Label("Words for a refusal")
	@Advanced
	@Format(CommaSeparatedStrings.class)
	@FormattedDefault("no,nope,never,rather not,don't,do not,"
		+ "nein,nee,nicht,kein,keine,keinesfalls,lieber nicht,auf keinen fall")
	List<String> getNegativeWords();
}
