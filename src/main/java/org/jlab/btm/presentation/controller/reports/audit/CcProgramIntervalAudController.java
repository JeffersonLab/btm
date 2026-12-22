package org.jlab.btm.presentation.controller.reports.audit;

import jakarta.ejb.EJB;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.math.BigInteger;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import org.jlab.btm.business.service.audit.CcProgramIntervalAudService;
import org.jlab.btm.persistence.entity.audit.CcProgramIntervalAud;
import org.jlab.btm.persistence.projection.TimelineChangeFilter;
import org.jlab.smoothness.business.util.TimeUtil;
import org.jlab.smoothness.presentation.util.Paginator;
import org.jlab.smoothness.presentation.util.ParamConverter;
import org.jlab.smoothness.presentation.util.ParamUtil;

/**
 * The State Timeline's change history: every add, change and removal of an interval, latest first;
 * or those of one interval, those that changed the program of some time in a range, such as a
 * shift, and those made by hand.
 */
@WebServlet(
    name = "CcProgramIntervalAudController",
    urlPatterns = {"/reports/activity-audit/cc-program-interval"})
public class CcProgramIntervalAudController extends HttpServlet {

  private static final int MAX_PER_PAGE = 25;

  @EJB CcProgramIntervalAudService audService;

  @Override
  protected void doGet(HttpServletRequest request, HttpServletResponse response)
      throws ServletException, IOException {
    BigInteger entityId;
    Date start;
    Date end;
    int offset;

    try {
      entityId = ParamConverter.convertBigInteger(request, "entityId");
      start = ParamConverter.convertFriendlyDateTime(request, "start");
      end = ParamConverter.convertFriendlyDateTime(request, "end");
      offset = ParamUtil.convertAndValidateNonNegativeInt(request, "offset", 0);
    } catch (Exception e) {
      response.sendError(HttpServletResponse.SC_BAD_REQUEST);
      return;
    }

    boolean byHand = "hand".equals(request.getParameter("source"));

    TimelineChangeFilter filter = new TimelineChangeFilter(entityId, start, end, byHand, null);

    List<CcProgramIntervalAud> changeList = audService.filterList(filter, offset, MAX_PER_PAGE);
    long totalRecords = audService.countFilterList(filter);

    Paginator paginator = new Paginator((int) totalRecords, offset, MAX_PER_PAGE);

    request.setAttribute("changeList", changeList);
    request.setAttribute("paginator", paginator);
    request.setAttribute("selectionMessage", describe(filter));

    request
        .getRequestDispatcher("/WEB-INF/views/reports/activity-audit/cc-program-interval.jsp")
        .forward(request, response);
  }

  private static String describe(TimelineChangeFilter filter) {
    SimpleDateFormat format = new SimpleDateFormat(TimeUtil.getFriendlyDateTimePattern());
    List<String> parts = new ArrayList<>();

    if (filter.entityId() != null) {
      parts.add("Interval " + filter.entityId());
    }

    if (filter.affectedStart() != null && filter.affectedEnd() != null) {
      parts.add(
          "Affecting "
              + format.format(filter.affectedStart())
              + " to "
              + format.format(filter.affectedEnd()));
    } else if (filter.affectedStart() != null) {
      parts.add("Affecting " + format.format(filter.affectedStart()) + " or later");
    } else if (filter.affectedEnd() != null) {
      parts.add("Affecting time before " + format.format(filter.affectedEnd()));
    }

    if (filter.byHand()) {
      parts.add("Made by hand");
    }

    return String.join(", ", parts);
  }
}
