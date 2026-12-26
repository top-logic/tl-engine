<%@page import="com.top_logic.mail.layout.I18NConstants"
%><%@page import="com.top_logic.mail.proxy.AbstractMailServerDaemon"
%><%@page import="com.top_logic.mail.proxy.MailReceiverService"
%><%@page import="com.top_logic.util.sched.Scheduler"
%><%@page import="com.top_logic.util.sched.task.Task"
%><%@page extends="com.top_logic.util.MaintenanceJspBase" contentType="text/html; charset=UTF-8"
%><%@taglib uri="basic" prefix="basic"
%><%@taglib uri="layout" prefix="layout"
%><%!
/** Name of the scheduled task that retrieves the mails. */
private static final String TASK_NAME = "MailServerDaemon";

/** Request parameter that marks a submitted form. */
private static final String DONE_PARAM = "done";

/** Value of the {@link #DONE_PARAM} in a submitted form. */
private static final String DONE_VALUE = "makeItSo";

/** Whether the application is connected to a mail server to receive mails from. */
private static boolean isReceiverActive() {
	return MailReceiverService.Module.INSTANCE.isActive() && MailReceiverService.getMailReceiverInstance() != null;
}

/** Activates the mail retrieval and prints the result. */
private void activateMailRetrieval() throws java.io.IOException {
	if (!isReceiverActive()) {
		printError(res(I18NConstants.ERROR_MAIL_RECEIVER_NOT_ACTIVE));
		return;
	}

	Scheduler scheduler = Scheduler.getSchedulerInstance();
	Task task = scheduler == null ? null : scheduler.getTaskByName(TASK_NAME);
	if (task instanceof AbstractMailServerDaemon) {
		((AbstractMailServerDaemon<?>) task).setActivated(true);
		printInfo(res(I18NConstants.MAIL_RETRIEVAL_ACTIVE));
	} else {
		printError(res(I18NConstants.ERROR_MAIL_TASK_NOT_FOUND__TASK.fill(TASK_NAME)));
	}
}
%><layout:html>
	<layout:head>
		<title>
			<% renderText(pageContext, I18NConstants.ACTIVATE_MAIL_DAEMON_JSP_TITLE); %>
		</title>
		<meta
			content="text/html; charset=UTF-8"
			http-equiv="Content-Type"
		/>
		<basic:cssLink/>
		<basic:script>
			services.ajax.ignoreTLAttributes = true;
		</basic:script>
	</layout:head>
	<layout:body>
		<basic:access>
			<h1>
				<% renderText(pageContext, I18NConstants.ACTIVATE_MAIL_DAEMON_JSP_TITLE); %>
			</h1>
			<%
			if (DONE_VALUE.equals(request.getParameter(DONE_PARAM))) {
				initWriter(out);
				activateMailRetrieval();
			} else {
				renderHtml(pageContext, I18NConstants.ACTIVATE_MAIL_DAEMON_JSP_DESCRIPTION__TASK.fill(TASK_NAME));
				%>
				<form method="post">
					<input name="<%= DONE_PARAM %>"
						type="hidden"
						value="<%= DONE_VALUE %>"
					/>
					<button class="tlButton cButton tl-cmd-button"
						type="submit"
					>
						<span class="tlButtonLabel">
							<% renderText(pageContext, I18NConstants.ACTIVATE_MAIL_DAEMON_JSP_START); %>
						</span>
					</button>
				</form>
				<%
			}
			%>
		</basic:access>
	</layout:body>
</layout:html>
