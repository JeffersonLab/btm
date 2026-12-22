<%@page contentType="text/html" pageEncoding="UTF-8"%>
<%@taglib prefix="c" uri="jakarta.tags.core"%>
<%@taglib prefix="fn" uri="jakarta.tags.functions"%>
<%@taglib prefix="fmt" uri="jakarta.tags.fmt"%>
<%@taglib prefix="s" uri="jlab.tags.smoothness"%>
<%@taglib prefix="t" tagdir="/WEB-INF/tags"%>
<%@taglib prefix="btm" uri="jlab.tags.btm"%>
<c:set var="title" value="CcProgramInterval Audit"/>
<c:set var="timePattern" value="dd-MMM-yyyy HH:mm:ss"/>
<t:report-page title="${title}">
    <jsp:attribute name="stylesheets">
    </jsp:attribute>
    <jsp:attribute name="scripts">
        <script>
            $(document).on("click", ".default-clear-panel", function () {
                $("#entity-id").val('');
                $("#source").val('');
                $("#start").val('');
                $("#end").val('');
                $("#date-range").val('custom').trigger('change');
                return false;
            });
        </script>
    </jsp:attribute>
    <jsp:body>
        <section>
            <s:filter-flyout-widget clearButton="true">
                <form class="filter-form" method="get" action="cc-program-interval">
                    <fieldset>
                        <legend>Time Affected</legend>
                        <s:date-range datetime="${true}" sevenAmOffset="${true}"/>
                    </fieldset>
                    <fieldset>
                        <legend>Change</legend>
                        <ul class="key-value-list">
                            <li>
                                <div class="li-key">
                                    <label for="source">Made</label>
                                </div>
                                <div class="li-value">
                                    <select id="source" name="source">
                                        <option value="">By hand or from EPICS</option>
                                        <option value="hand"${param.source eq 'hand' ? ' selected="selected"' : ''}>By hand</option>
                                    </select>
                                </div>
                            </li>
                            <li>
                                <div class="li-key">
                                    <label for="entity-id">Interval ID</label>
                                </div>
                                <div class="li-value">
                                    <input type="text" id="entity-id" name="entityId" value="${fn:escapeXml(param.entityId)}"/>
                                </div>
                            </li>
                        </ul>
                    </fieldset>
                    <input type="hidden" class="offset-input" name="offset" value="0"/>
                    <input class="filter-form-submit-button" type="submit" value="Apply"/>
                </form>
            </s:filter-flyout-widget>
            <h2 class="page-header-title">Activity Audit: CcProgramInterval <c:out value="${selectionMessage}"/></h2>
            <ul class="bracket-horizontal-nav">
                <li><a href="${pageContext.request.contextPath}/reports/activity-audit">Transactions</a></li>
                <li><a href="${pageContext.request.contextPath}/reports/activity-audit/exp-shift">ExpShift</a></li>
                <li><a href="${pageContext.request.contextPath}/reports/activity-audit/cc-shift">CcShift</a></li>
                <li><a href="${pageContext.request.contextPath}/reports/activity-audit/exp-hour">ExpHour</a></li>
                <li><a href="${pageContext.request.contextPath}/reports/activity-audit/cc-acc-hour">CcAccHour</a></li>
                <li>CcProgramInterval</li>
            </ul>
            <p>Changes to the <a href="${pageContext.request.contextPath}/state-timeline">State Timeline</a>,
                latest first: each interval added, changed or removed, by hand or from the program PV (EPICS).
                Changes made before this history was kept are not listed.
                Time Affected is the time whose program a change changed, which can reach well beyond the
                interval's start: removing an interval changes the program until the next one. Choose a
                Time Affected range, such as a shift, to list only the changes that changed a program within it.
                <c:if test="${selectionMessage ne ''}">
                    <a href="${pageContext.request.contextPath}/reports/activity-audit/cc-program-interval">Show
                        every change</a>.
                </c:if>
            </p>
            <c:choose>
                <c:when test="${fn:length(changeList) == 0}">
                    <div class="message-box">Found 0 changes</div>
                </c:when>
                <c:otherwise>
                    <div class="message-box">Showing changes <fmt:formatNumber value="${paginator.startNumber}"/> - <fmt:formatNumber value="${paginator.endNumber}"/> of <fmt:formatNumber value="${paginator.totalRecords}"/></div>
                    <table id="change-table" class="data-table stripped-table">
                        <thead>
                            <tr>
                                <th>Modified Date</th>
                                <th>Modified By</th>
                                <th>Computer</th>
                                <th>Change</th>
                                <th>Program</th>
                                <th>Start</th>
                                <th>Before the Change</th>
                                <th>Time Affected</th>
                                <th>Interval ID</th>
                                <th>Revision ID</th>
                            </tr>
                        </thead>
                        <tbody>
                            <c:forEach items="${changeList}" var="change">
                                <fmt:formatDate value="${change.startDate}" pattern="dd MMM yyyy HH:mm:ss z" var="startWithZone"/>
                                <tr>
                                    <td><fmt:formatDate value="${change.revision.revisionDate}" pattern="${timePattern}"/></td>
                                    <td><c:out value="${change.revision.username != null ? s:formatUsername(change.revision.username) : 'EPICS'}"/></td>
                                    <td><c:if test="${change.revision.address ne null}"><c:out value="${btm:getHostnameFromIp(change.revision.address)}"/></c:if></td>
                                    <td>
                                        <c:choose>
                                            <c:when test="${change.type eq 'ADD'}">Added</c:when>
                                            <c:when test="${change.type eq 'MOD'}">Changed</c:when>
                                            <c:otherwise>Removed</c:otherwise>
                                        </c:choose>
                                    </td>
                                    <td><c:out value="${change.program.label}"/></td>
                                    <td title="${startWithZone}"><fmt:formatDate value="${change.startDate}" pattern="${timePattern}"/></td>
                                    <td>
                                        <c:if test="${change.previous ne null}">
                                            <c:out value="${change.previous.program.label}"/> from
                                            <fmt:formatDate value="${change.previous.startDate}" pattern="${timePattern}"/>
                                        </c:if>
                                    </td>
                                    <td>
                                        <c:forEach items="${change.spanList}" var="span">
                                            <div class="affected-span">
                                                <fmt:formatDate value="${span.startDate}" pattern="${timePattern}"/>
                                                <c:choose>
                                                    <c:when test="${span.endDate ne null}">
                                                        to <fmt:formatDate value="${span.endDate}" pattern="${timePattern}"/>:
                                                    </c:when>
                                                    <c:otherwise>
                                                        <span title="To the end of the timeline when the change was made">on</span>:
                                                    </c:otherwise>
                                                </c:choose>
                                                <c:out value="${span.programBefore ne null ? span.programBefore.label : 'no program'}"/>
                                                →
                                                <c:out value="${span.programAfter ne null ? span.programAfter.label : 'no program'}"/>
                                            </div>
                                        </c:forEach>
                                    </td>
                                    <td><a title="This interval's changes" href="${pageContext.request.contextPath}/reports/activity-audit/cc-program-interval?entityId=${change.ccProgramIntervalId}"><c:out value="${change.ccProgramIntervalId}"/></a></td>
                                    <td><c:out value="${change.revision.id}"/></td>
                                </tr>
                            </c:forEach>
                        </tbody>
                    </table>
                    <div class="entity-controls">
                        <button class="previous-button" type="button" data-offset="${paginator.previousOffset}" value="Previous"${paginator.previous ? '' : ' disabled="disabled"'}>Previous</button>
                        <button class="next-button" type="button" data-offset="${paginator.nextOffset}" value="Next"${paginator.next ? '' : ' disabled="disabled"'}>Next</button>
                    </div>
                </c:otherwise>
            </c:choose>
        </section>
    </jsp:body>
</t:report-page>
