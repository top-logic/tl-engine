<%@page extends="com.top_logic.util.NoContextJspBase" session="false"
%><%@taglib uri="basic" prefix="basic"
%>
<basic:html>
	<head>
		<title>
			<basic:text key="<%= com.top_logic.base.accesscontrol.I18NConstants.ERROR_SET_COOKIES %>"/>
		</title>
		<basic:cssLink/>
	</head>

	<body bgcolor="white">
		<table
			align="center"
			cellpadding="10"
		>
			<tr>
				<td class="content"
					align="center"
					bgcolor="#eeeeee"
				>
					<basic:text key="<%= com.top_logic.base.accesscontrol.I18NConstants.ERROR_SET_COOKIES.tooltip() %>"/>
				</td>
			</tr>
		</table>
	</body>
</basic:html>