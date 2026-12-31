/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.demo.issues;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.function.Predicate;
import java.util.function.Supplier;

import com.top_logic.basic.LongID;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataProxy;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLObject;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tracker.Issue;
import com.top_logic.tracker.IssueAttachment;
import com.top_logic.tracker.IssueChange;
import com.top_logic.tracker.IssueComment;
import com.top_logic.tracker.IssueLabel;
import com.top_logic.tracker.IssueState;
import com.top_logic.tracker.IssueTracker;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * {@link IssueTracker} whose issues are objects of the model <code>demo.issues</code>.
 *
 * <p>
 * It behaves like a server of its own: each operation runs with the rights of the tracker instead of
 * those of the user who reports something, and an issue stays filed if the changes of the caller are
 * rolled back.
 * </p>
 */
public class DemoTracker implements IssueTracker {

	/** The account of the tracker that files the issues and writes the comments. */
	public static final String AUTHOR = "albert";

	/** Type of an issue. */
	public static final String ISSUE = "demo.issues:Issue";

	private static final String COMMENT = "demo.issues:Comment";

	private static final String ATTACHMENT = "demo.issues:Attachment";

	private static final String STATE_PREFIX = "demo.issues:IssueState#";

	private static final String NUMBER = "number";

	private static final String TITLE = "title";

	private static final String TEXT = "text";

	private static final String STATE = "state";

	private static final String LABELS = "labels";

	private static final String AUTHOR_ATTRIBUTE = "author";

	private static final String CREATED_AT = "createdAt";

	private static final String UPDATED_AT = "updatedAt";

	private static final String COMMENTS = "comments";

	private static final String ATTACHMENTS = "attachments";

	private static final String NAME = "name";

	private static final String FILE = "file";

	private static final String ATTACHED_AT = "attachedAt";

	/** Path segment before the number of an issue, see the route of the page "Issues". */
	private static final String ISSUE_ROUTE = "/issue/";

	/** Serializes the changes, so that each issue gets a number of its own. */
	private static final Object CHANGES = new Object();

	private final String _url;

	private final String _place;

	/**
	 * Creates a {@link DemoTracker}.
	 *
	 * @param url
	 *        The address of the page showing the issues.
	 * @param place
	 *        See {@link #name()}.
	 */
	DemoTracker(String url, String place) {
		_url = url;
		_place = place;
	}

	@Override
	public String name() {
		return _place;
	}

	@Override
	public String id() {
		return _url;
	}

	@Override
	public boolean isExternal() {
		return false;
	}

	@Override
	public List<String> labels() {
		return serve(() -> allIssues().stream()
			.flatMap(issue -> labels(issue).stream())
			.distinct()
			.sorted()
			.toList());
	}

	@Override
	public List<String> unknownLabels(List<String> names) {
		return List.of();
	}

	@Override
	public List<String> ensureLabels(List<IssueLabel> labels) {
		return List.of();
	}

	@Override
	public List<Issue> list(IssueState state, List<String> labels, int page, int limit) {
		return page(state, issue -> issue.labels().containsAll(labels), page, limit).stream()
			.map(issue -> new Issue(issue.number(), issue.title(), null, issue.labels(), issue.state(),
				issue.author(), issue.createdAt(), issue.updatedAt(), issue.webUrl()))
			.toList();
	}

	@Override
	public List<Issue> search(String text, IssueState state, int page, int limit) {
		String pattern = text.strip().toLowerCase(Locale.ROOT);
		return page(state, issue -> contains(issue.title(), pattern) || contains(issue.body(), pattern), page, limit);
	}

	private static boolean contains(String value, String pattern) {
		return value.toLowerCase(Locale.ROOT).contains(pattern);
	}

	private List<Issue> page(IssueState state, Predicate<Issue> filter, int page, int limit) {
		return serve(() -> allIssues().stream()
			.map(this::issue)
			.filter(issue -> state == null || issue.state() == state)
			.filter(filter)
			.sorted(Comparator.comparingInt(Issue::number).reversed())
			.skip((page - 1L) * limit)
			.limit(limit)
			.toList());
	}

	@Override
	public Issue get(int number) {
		return serve(() -> issue(find(number)));
	}

	@Override
	public List<IssueComment> comments(int number) {
		return serve(() -> children(find(number), COMMENTS).stream().map(DemoTracker::comment).toList());
	}

	@Override
	public Issue create(String title, String body, List<String> labels) {
		return change(() -> {
			int number = allIssues().stream().mapToInt(DemoTracker::number).max().orElse(0) + 1;
			Date now = new Date();
			TLObject issue = create(ISSUE, null);
			issue.tUpdateByName(NUMBER, Integer.valueOf(number));
			issue.tUpdateByName(TITLE, title);
			issue.tUpdateByName(TEXT, body);
			issue.tUpdateByName(STATE, classifier(IssueState.OPEN));
			issue.tUpdateByName(LABELS, labels);
			issue.tUpdateByName(AUTHOR_ATTRIBUTE, AUTHOR);
			issue.tUpdateByName(CREATED_AT, now);
			issue.tUpdateByName(UPDATED_AT, now);
			return issue(issue);
		});
	}

	@Override
	public IssueComment comment(int number, String body) {
		return change(() -> {
			TLObject issue = find(number);
			Date now = new Date();
			TLObject comment = create(COMMENT, issue);
			comment.tUpdateByName(TEXT, body);
			comment.tUpdateByName(AUTHOR_ATTRIBUTE, AUTHOR);
			comment.tUpdateByName(CREATED_AT, now);
			add(issue, COMMENTS, comment);
			issue.tUpdateByName(UPDATED_AT, now);
			return comment(comment);
		});
	}

	@Override
	public boolean acceptsAttachments() {
		return true;
	}

	@Override
	public IssueAttachment attach(int number, BinaryData file) {
		return change(() -> {
			TLObject issue = find(number);
			List<String> used = children(issue, ATTACHMENTS).stream()
				.map(attachment -> (String) attachment.tValueByName(NAME))
				.toList();
			String name = file.getName();
			for (int n = 2; used.contains(name); n++) {
				name = n + "-" + file.getName();
			}
			Date now = new Date();
			TLObject attachment = create(ATTACHMENT, issue);
			attachment.tUpdateByName(NAME, name);
			attachment.tUpdateByName(FILE, renamed(file, name));
			attachment.tUpdateByName(ATTACHED_AT, now);
			add(issue, ATTACHMENTS, attachment);
			issue.tUpdateByName(UPDATED_AT, now);
			return new IssueAttachment(name, webUrl(number));
		});
	}

	@Override
	public Issue update(int number, IssueChange change) {
		return change(() -> {
			TLObject issue = find(number);
			if (change.title() != null) {
				issue.tUpdateByName(TITLE, change.title());
			}
			if (change.body() != null) {
				issue.tUpdateByName(TEXT, change.body());
			}
			if (change.labels() != null) {
				issue.tUpdateByName(LABELS, change.labels());
			}
			if (change.state() != null) {
				issue.tUpdateByName(STATE, classifier(change.state()));
			}
			issue.tUpdateByName(UPDATED_AT, new Date());
			return issue(issue);
		});
	}

	private TLObject find(int number) {
		return allIssues().stream()
			.filter(issue -> number(issue) == number)
			.findFirst()
			.orElseThrow(() -> new TopLogicException(
				com.top_logic.tracker.I18NConstants.ERROR_ISSUE_NOT_FOUND__PLACE_NUMBER
					.fill(_place, Integer.valueOf(number))));
	}

	private Issue issue(TLObject issue) {
		int number = number(issue);
		return new Issue(number, (String) issue.tValueByName(TITLE),
			StringServices.nonNull((String) issue.tValueByName(TEXT)), labels(issue),
			IssueState.valueOf(((TLClassifier) issue.tValueByName(STATE)).getName()),
			(String) issue.tValueByName(AUTHOR_ATTRIBUTE), ((Date) issue.tValueByName(CREATED_AT)).toInstant(),
			((Date) issue.tValueByName(UPDATED_AT)).toInstant(), webUrl(number));
	}

	private String webUrl(int number) {
		return _url + ISSUE_ROUTE + number;
	}

	private static IssueComment comment(TLObject comment) {
		return new IssueComment(((LongID) comment.tIdLocal()).longValue(), (String) comment.tValueByName(AUTHOR_ATTRIBUTE),
			(String) comment.tValueByName(TEXT), ((Date) comment.tValueByName(CREATED_AT)).toInstant());
	}

	private static List<TLObject> allIssues() {
		return MetaElementUtil.getAllInstancesOf(type(ISSUE), TLObject.class);
	}

	private static int number(TLObject issue) {
		return ((Number) issue.tValueByName(NUMBER)).intValue();
	}

	@SuppressWarnings("unchecked")
	private static List<String> labels(TLObject issue) {
		Collection<String> labels = (Collection<String>) issue.tValueByName(LABELS);
		return labels == null ? List.of() : List.copyOf(labels);
	}

	@SuppressWarnings("unchecked")
	private static List<TLObject> children(TLObject issue, String reference) {
		return List.copyOf((Collection<TLObject>) issue.tValueByName(reference));
	}

	private static void add(TLObject issue, String reference, TLObject child) {
		List<TLObject> children = new ArrayList<>(children(issue, reference));
		children.add(child);
		issue.tUpdateByName(reference, children);
	}

	private static TLObject create(String type, TLObject container) {
		return ModelService.getInstance().getFactory().createObject(type(type), container);
	}

	private static TLClass type(String name) {
		return (TLClass) TLModelUtil.findType(name);
	}

	private static TLClassifier classifier(IssueState state) {
		return TLModelUtil.findPart(STATE_PREFIX + state.name());
	}

	private static BinaryData renamed(BinaryData file, String name) {
		return new BinaryDataProxy(file) {
			@Override
			public String getName() {
				return name;
			}

			@Override
			protected BinaryData createBinaryData() {
				return file;
			}
		};
	}

	private static <T> T change(Supplier<T> change) {
		synchronized (CHANGES) {
			return serve(() -> {
				KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
				try (Transaction tx = kb.beginTransaction()) {
					T result = change.get();
					tx.commit();
					return result;
				}
			});
		}
	}

	/**
	 * Runs an operation in a thread of its own: only a new interaction sees what others committed
	 * meanwhile, and has a transaction independent of the one of the caller.
	 */
	private static <T> T serve(Supplier<T> operation) {
		FutureTask<T> task =
			new FutureTask<>(() -> ThreadContext.inSystemContext(DemoTracker.class, operation::get));
		new Thread(task, DemoTracker.class.getSimpleName()).start();
		try {
			return task.get();
		} catch (ExecutionException ex) {
			if (ex.getCause() instanceof TopLogicException problem) {
				throw problem;
			}
			throw new IllegalStateException("The operation of the issue tracker failed.", ex.getCause());
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("Interrupted while waiting for the issue tracker.", ex);
		}
	}

}
