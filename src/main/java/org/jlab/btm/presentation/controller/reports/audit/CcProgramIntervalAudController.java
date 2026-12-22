package org.jlab.btm.presentation.controller.reports.audit;

import jakarta.ejb.EJB;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.math.BigInteger;
import java.util.List;
import org.jlab.btm.business.service.audit.CcProgramIntervalAudService;
import org.jlab.btm.persistence.entity.audit.CcProgramIntervalAud;
import org.jlab.smoothness.presentation.util.Paginator;
import org.jlab.smoothness.presentation.util.ParamConverter;
import org.jlab.smoothness.presentation.util.ParamUtil;

/**
 * The State Timeline's change history: every add, change and removal of an interval, latest first,
 * or those of one interval.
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
    int offset;

    try {
      entityId = ParamConverter.convertBigInteger(request, "entityId");
      offset = ParamUtil.convertAndValidateNonNegativeInt(request, "offset", 0);
    } catch (RuntimeException e) {
      response.sendError(HttpServletResponse.SC_BAD_REQUEST);
      return;
    }

    List<CcProgramIntervalAud> changeList = audService.filterList(entityId, offset, MAX_PER_PAGE);
    long totalRecords = audService.countFilterList(entityId);

    Paginator paginator = new Paginator((int) totalRecords, offset, MAX_PER_PAGE);

    request.setAttribute("changeList", changeList);
    request.setAttribute("paginator", paginator);
    request.setAttribute("selectionMessage", entityId == null ? "" : "Interval " + entityId);

    request
        .getRequestDispatcher("/WEB-INF/views/reports/activity-audit/cc-program-interval.jsp")
        .forward(request, response);
  }
}
