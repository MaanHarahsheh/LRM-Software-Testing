package controller;

import filter.SessionKeys;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.sql.*;
import java.time.*;
import java.util.*;
import model.DatabaseConnection;
import model.User;
import model.resource.*;
import model.reservation.ReservationDAO;
import static model.resource.factory.ResourceFactory.id;

@WebServlet("/reservation/*")
public final class ReservationServlet extends HttpServlet {
    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse res) throws ServletException, IOException {
        handle(req, res, false);
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse res) throws ServletException, IOException {
        handle(req, res, true);
    }

    private void handle(HttpServletRequest req, HttpServletResponse res, boolean post)
            throws ServletException, IOException {
        req.setCharacterEncoding("UTF-8");
        var actor = (User.Account) req.getAttribute("account");
        String path = Objects.toString(req.getPathInfo(), "/list");
        try (var db = DatabaseConnection.getConnection()) {
            var catalog = new Catalog(db, actor);
            var reservations = new Reservations(db, actor);
            var dao = new ReservationDAO(db, actor);
            req.setAttribute("manager", catalog.manager());
            req.setAttribute("system", catalog.system());
            String resource = req.getParameter("resourceId");
            if (post) {
                String token = req.getParameter("token");
                if (token == null || !token.equals(req.getSession().getAttribute(SessionKeys.FORM_TOKEN))) {
                    throw new SecurityException();
                }
                db.setAutoCommit(false);
                try {
                    switch (path) {
                        case "/create" -> {
                            String purpose = value(req, "purpose");
                            if ("Faculty Member".equals(actor.role()) && !Set.of("RESEARCH","TEACHING").contains(purpose)) {
                                throw new IllegalArgumentException("Select Research or Teaching.");
                            }
                            reservations.request(id(resource), LocalDate.parse(value(req,"date","reservationDate")),
                                    LocalTime.parse(value(req,"start","startTime")), LocalTime.parse(value(req,"end","endTime")),
                                    "Student".equals(actor.role()) ? "ACADEMIC" : purpose, value(req,"notes"));
                        }
                        case "/approve", "/reject", "/cancel", "/complete" -> {
                            long booking = id(value(req,"id","reservationId"));
                            reservations.change(resource == null ? dao.lookupResourceId(booking) : id(resource),
                                    booking, path.substring(1), value(req,"reason","rejectionReason"));
                        }
                        default -> throw new NoSuchElementException();
                    }
                    db.commit();
                } catch (RuntimeException | SQLException e) {
                    db.rollback();
                    throw e;
                }
                res.sendRedirect(req.getContextPath() + "/reservation/list");
                return;
            }
            Long resourceId = resource == null ? null : id(resource);
            String page;
            switch (path) {
                case "/create" -> {
                    if (catalog.manager()) throw new SecurityException();
                    req.setAttribute("resources", catalog.list(true));
                    page = "create";
                }
                case "/history" -> {
                    req.setAttribute("history", dao.history(resourceId));
                    page = "history";
                }
                case "/", "/list", "/manage" -> {
                    if (path.equals("/manage") && !catalog.manager()) throw new SecurityException();
                    req.setAttribute("bookings", reservations.list(resourceId));
                    page = catalog.manager() ? "manage" : "list";
                }
                default -> throw new NoSuchElementException();
            }
            req.getRequestDispatcher("/WEB-INF/pages/reservation/" + page + ".jsp").forward(req, res);
            return;
        } catch (DateTimeException e) {
            res.setStatus(400);
            req.setAttribute("error", "Enter a valid date and both times.");
        } catch (IllegalArgumentException e) {
            res.setStatus(400);
            req.setAttribute("error", e.getMessage());
        } catch (SecurityException | NoSuchElementException e) {
            res.setStatus(403);
            req.setAttribute("error", "You cannot access this reservation. Check your assignment or reload the form.");
        } catch (SQLException e) {
            log("Reservation operation failed", e);
            res.setStatus(503);
            req.setAttribute("error", "Reservations are unavailable. Check the database setup and try again.");
        }
        req.getRequestDispatcher("/WEB-INF/pages/resource/error.jsp").forward(req,res);
    }

    private static String value(HttpServletRequest request, String key) {
        return Objects.toString(request.getParameter(key), "").strip();
    }

    private static String value(HttpServletRequest request, String key, String alternate) {
        return value(request, request.getParameter(key) == null ? alternate : key);
    }
}
