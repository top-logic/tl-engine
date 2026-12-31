---
description: Read before letting users report problems and wishes to an issue tracker through the AI agents - the module tl-ai-feedback with the skill tl-feedback, the tools feedback.searchIssues, feedback.createIssue and feedback.commentIssue, the FeedbackService with its variables (tl_feedback_tracker, tl_feedback_url, tl_feedback_place, tl_feedback_user), the secret tl_feedback_token and the client TLS (tls) for a server with an own CA or a client certificate, the card that shows what is sent, the mandatory search for duplicates, attached files and the log of the chat.
order: 68
---

# Reporting problems and wishes

With the optional module `tl-ai-feedback`, a user reports a problem or a wish in the chat. The agent helps first, searches the issue tracker for the subject, and files an issue or writes a comment after the user confirmed it. There is no dialog of its own.

## Adding it to an application

The application depends on the module and on the one that connects its kind of issue tracker, see [issue trackers](doc:issue-trackers#connectors):

```xml
<dependency>
	<groupId>com.top-logic</groupId>
	<artifactId>tl-ai-feedback</artifactId>
</dependency>
<dependency>
	<groupId>com.top-logic</groupId>
	<artifactId>tl-tracker-gitea</artifactId>
</dependency>
```

| Variable | Alias | Value |
|---|---|---|
| `tl_feedback_tracker` | `%FEEDBACK_TRACKER%` | the kind of issue tracker, e.g. `gitea`; empty: nothing can be reported |
| `tl_feedback_url` | `%FEEDBACK_URL%` | the address of the server, if the kind has no public one |
| `tl_feedback_place` | `%FEEDBACK_PLACE%` | the repository, project or component the issues are filed in |
| `tl_feedback_user` | `%FEEDBACK_USER%` | the user name, if the kind signs in with one |
| `tl_feedback_token` | (secret) | the access token or password, if the kind needs credentials |

All issues are filed with this one account, so it needs the right to search, create, comment and attach, and no other. The access token is a [secret](doc:credentials/secret-stores) of the installation and is looked up at each use.

For a server whose certificate is issued by an own CA, or that requires a client certificate, the application adds the module `tl-credential-tls` and configures the [client TLS](doc:credentials/client-tls) of the connection. Leave out the elements that are not needed:

```xml
<config service-class="com.top_logic.ai.feedback.FeedbackService">
	<instance class="com.top_logic.ai.feedback.FeedbackService">
		<tls class="com.top_logic.credential.tls.SecretClientTLS">
			<ca name="my_tracker_ca"/>
			<cert name="my_tracker_cert"/>
			<key name="my_tracker_key"/>
		</tls>
	</instance>
</config>
```

`FeedbackService.problem()` says what is missing, also a secret of the client TLS. As long as there is a problem, the skill is not offered (`<offered-if class="com.top_logic.ai.feedback.FeedbackCondition"/>`), the tools are left out, and both name the reason to an agent that is asked for them. Incomplete settings are also logged when the application starts.

A kind of issue tracker of the application's own, a [`TrackerProviderType`](doc:issue-trackers) whose issues are objects of the application, needs no token: its `usesCredentials()` returns `false`. The `isExternal()` of its `IssueTracker` returns `false` as well, so that the card does not say the data leaves the application. The demo application `tl-ai-demo` has one of the name `demo`.

The skill `tl-feedback` belongs to `TL_SingleAgent`. An agent of the application names it in its `<skills>`. The tools are in the group `feedback`, which a [tool access policy](doc:ai/security/tool-access-configuration) has to grant.

## What the user sees and what is sent

- `createIssue` and `commentIssue` [ask at every call](doc:ai/security/tool-authorization#tools-that-ask-at-every-call). The card is headed by what the call does ("Create an issue: …") in the language of the user, says whether data leaves the application, and shows the server and the place, the title or the issue commented on, the complete text, and each file with name and size. The text is shown as plain text, not rendered, with its invisible characters named by their code.
- The text ends with a line naming the user, because the issue tracker knows only the account of the application. It is part of the text on the card.
- Exactly what the card shows is sent. Files are copied when the card is made, so a change of a file in between has no effect.
- The answers of the tools give the link to the issue as complete Markdown, which the agent copies unchanged. They say that the call is done and that nothing waits for a confirmation any more, so that the agent does not announce a card that is already answered.
- Everybody who may use the skill can read all issues of the place through `searchIssues`. Use a place whose issues all users may see.

## Duplicates

`createIssue` searches again on the server, in open and closed issues, by the title, the search texts of the agent and the longest words of the title. As long as it finds an issue the agent did not list in `otherSubjects`, it refuses the call and names these issues. The search runs before the user is asked and again before the issue is filed.

## Files and the log of the chat

- Only files of the running chat are attached that the user may read, at most ten. A call has to state both the files and whether the log is sent, also if there are none: a file the agent only mentions in the text would otherwise be missing unnoticed. The answer of the tool names what is attached.
- `attachSessionLog` attaches the log of the chat as HTML for reading and as JSON with everything recorded, including the thinking of the agent, the runs of subagents and the results of tools. Characters that show nothing or turn the writing direction are visible in both files: the HTML names them (`U+202E`), the JSON has them as escape sequences, which keep the recorded text. It is read with the rights of the user: without the right to read the turns of a run (`tl.ai.execution:AgentExecution#transcriptHtml`), that run is missing. The card says so for both files, and so does the skill when it asks for consent, before the issue is filed. It asks only if answers or tool calls of the agent are part of the problem.
- The skill asks for a screenshot in the answer that ends the run, never with `askUser`: the answer to a question is text only, and while the question waits, the message box sends nothing. The user attaches the picture to the next message.
- If a file cannot be attached, the issue stays and the answer names the file and the reason. If the issue tracker did not confirm a file, the agent asks the user to look at the issue instead of sending it again.
- A kind of issue tracker without attachments (GitHub) refuses the call before the user is asked; the agent offers to send the text alone.

## Trying and testing it

- `tl-ai-demo` files the issues in its own model, without a server and an account: tell Albert about a problem and look at the page *Issues*. The variables above select a real issue tracker instead.
- `tl-ai-eval` holds conversations that test the skill, see [testing](doc:ai/testing#conversations-on-reporting-a-problem).
