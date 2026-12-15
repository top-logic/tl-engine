/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import java.util.stream.Stream;

import com.top_logic.ai.core.message.AssistantMessage;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.message.ThinkingContent;
import com.top_logic.ai.tool.api.ToolSchema;

/**
 * Removes from a conversation what the provider about to receive it cannot accept.
 *
 * <p>
 * A thinking block is not portable. Anthropic mints a signature for every one it emits and refuses
 * the block back without it ({@code messages.N.content.M.thinking.signature: Field required}), while
 * {@code OpenAI} mints an {@code encrypted_content} of its own that means nothing to Anthropic.
 * Replaying such a block to the wrong provider - or to the right one without its token - fails the
 * request, and because the block stays in memory it fails every request after it: the conversation
 * is dead from that point on.
 * </p>
 *
 * <p>
 * Anthropic's signature also binds a block to everything the request contains before it - the system
 * prompt, the tools and all earlier messages including their thinking. Behind a changed prefix the
 * API refuses the block ({@code Invalid signature in thinking block}). Each answer is therefore
 * {@link Sanitized#stamp(AssistantMessage) stamped} with the {@link PrefixFingerprint} of its request,
 * and a model of the family {@link ApiFamilies#ANTHROPIC} gets its thinking back only where the
 * fingerprint is the same.
 * </p>
 *
 * <p>
 * Blocks are therefore dropped rather than repaired. Thinking is the model's own scratchpad; losing
 * it from the replayed history costs continuity of reasoning, which is a far smaller price than a
 * conversation that can no longer be continued.
 * </p>
 *
 * @see ThinkingContent#provider()
 * @see ThinkingContent#prefixFingerprint()
 */
public final class MessageHistorySanitizer {

	private MessageHistorySanitizer() {
		// Static utility.
	}

	/**
	 * The conversation as a provider may receive it.
	 *
	 * @param messages
	 *        The messages to send; the given list itself when nothing had to go.
	 * @param fingerprint
	 *        {@link PrefixFingerprint} of the request with these messages, which is what precedes the
	 *        answer to it.
	 * @param changedPrefixes
	 *        Indexes, in the given conversation, of the messages whose thinking was left out because
	 *        something before them differs from what the model was sent when it answered, or because
	 *        it is not recorded what that was.
	 */
	public record Sanitized(List<Message> messages, String fingerprint, List<Integer> changedPrefixes) {

		/**
		 * The given answer to the request, its thinking stamped with the {@link #fingerprint()}.
		 */
		public AssistantMessage stamp(AssistantMessage answer) {
			if (!hasThinking(answer)) {
				return answer;
			}
			List<ContentPart> content = new ArrayList<>(answer.content().size());
			for (ContentPart part : answer.content()) {
				content.add(part instanceof ThinkingContent thinking
					? thinking.withPrefixFingerprint(fingerprint) : part);
			}
			return withContent(answer, content);
		}
	}

	/**
	 * The conversation as the given provider may receive it.
	 *
	 * <p>
	 * A model of the family {@link ApiFamilies#ANTHROPIC} gets the thinking of an answer completely or
	 * not at all, because each block also depends on the blocks before it in the same answer.
	 * </p>
	 *
	 * @param messages
	 *        the conversation to send
	 * @param providerId
	 *        catalog ID of the provider that will receive it, e.g. {@code "anthropic"}
	 * @param apiFamily
	 *        {@link LLMProviderConfig#getApiFamily(String) API family} of the model that will receive
	 *        it, {@code null} if it is not known
	 * @param systemPrompt
	 *        the system prompt of the request
	 * @param tools
	 *        the tools of the request
	 * @return a conversation the provider accepts
	 */
	public static Sanitized sanitize(List<Message> messages, String providerId, String apiFamily,
			String systemPrompt, List<ToolSchema> tools) {
		boolean prefixBound = ApiFamilies.ANTHROPIC.equals(apiFamily);
		// Covers exactly what is let through, so an answer given after thinking was left out matches
		// as long as the same thinking is left out again.
		PrefixFingerprint prefix = new PrefixFingerprint(systemPrompt, tools);
		List<Integer> changedPrefixes = new ArrayList<>();
		List<Message> result = null;
		for (int index = 0; index < messages.size(); index++) {
			Message message = messages.get(index);
			Message sent = message;
			if (message instanceof AssistantMessage assistant && hasThinking(assistant)) {
				Predicate<ThinkingContent> kept = thinking -> isReplayable(thinking, providerId);
				if (prefixBound) {
					boolean replayable = thinkingOf(assistant).allMatch(kept);
					if (replayable && !isStampedWith(assistant, prefix.value())) {
						changedPrefixes.add(Integer.valueOf(index));
						replayable = false;
					}
					boolean keepAll = replayable;
					kept = thinking -> keepAll;
				}
				sent = withThinking(assistant, kept);
			}
			if (sent != message && result == null) {
				result = new ArrayList<>(messages.subList(0, index));
			}
			if (sent == null) {
				continue;
			}
			if (result != null) {
				result.add(sent);
			}
			prefix.add(sent);
		}
		return new Sanitized(result == null ? messages : result, prefix.value(), changedPrefixes);
	}

	/**
	 * Whether this block means something to the given provider.
	 *
	 * <p>
	 * Two conditions, and both are necessary: the block must come from that same provider, and it
	 * must carry the token that provider issued for it. An unknown origin counts as foreign - a
	 * block recorded before origins were tracked could have come from anywhere.
	 * </p>
	 */
	public static boolean isReplayable(ThinkingContent thinking, String providerId) {
		if (thinking.continuityToken() == null || thinking.continuityToken().isBlank()) {
			return false;
		}
		String origin = thinking.provider();
		return origin != null && providerId != null
			&& origin.toLowerCase(Locale.ROOT).equals(providerId.toLowerCase(Locale.ROOT));
	}

	private static boolean isStampedWith(AssistantMessage message, String fingerprint) {
		return thinkingOf(message).allMatch(thinking -> fingerprint.equals(thinking.prefixFingerprint()));
	}

	private static boolean hasThinking(AssistantMessage message) {
		return thinkingOf(message).findAny().isPresent();
	}

	private static Stream<ThinkingContent> thinkingOf(AssistantMessage message) {
		return message.content().stream().filter(ThinkingContent.class::isInstance).map(ThinkingContent.class::cast);
	}

	/**
	 * The message with only the accepted thinking, the given message itself if all is accepted.
	 *
	 * @return <code>null</code> for a message whose only content was thinking that is not accepted:
	 *         it has nothing left to say, and the providers reject an empty assistant message.
	 */
	private static AssistantMessage withThinking(AssistantMessage message, Predicate<ThinkingContent> accepted) {
		List<ContentPart> content = message.content().stream()
			.filter(part -> !(part instanceof ThinkingContent thinking) || accepted.test(thinking))
			.toList();
		if (content.size() == message.content().size()) {
			return message;
		}
		return content.isEmpty() ? null : withContent(message, content);
	}

	private static AssistantMessage withContent(AssistantMessage message, List<ContentPart> content) {
		return new AssistantMessage(message.id(), message.timestamp(), content, message.usage(),
			message.finishReason());
	}
}
