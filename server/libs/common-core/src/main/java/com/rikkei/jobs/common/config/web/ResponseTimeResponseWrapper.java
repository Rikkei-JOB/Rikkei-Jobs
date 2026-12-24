package com.rikkei.jobs.common.config.web;

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;
import java.io.IOException;
import java.io.PrintWriter;

/** Đặt header X-Response-Time đúng một lần, ngay trước khi body bắt đầu ghi (sau đó không thêm header được nữa). */
class ResponseTimeResponseWrapper extends HttpServletResponseWrapper {

    private final long started;
    private boolean stamped;

    ResponseTimeResponseWrapper(HttpServletResponse response, long started) {
        super(response);
        this.started = started;
    }

    void stamp() {
        if (!stamped && !isCommitted()) {
            setHeader(ResponseTimeFilter.HEADER, ((System.nanoTime() - started) / 1_000_000) + "ms");
        }
        stamped = true;
    }

    @Override
    public ServletOutputStream getOutputStream() throws IOException {
        stamp();
        return super.getOutputStream();
    }

    @Override
    public PrintWriter getWriter() throws IOException {
        stamp();
        return super.getWriter();
    }

    @Override
    public void flushBuffer() throws IOException {
        stamp();
        super.flushBuffer();
    }

    @Override
    public void sendError(int sc) throws IOException {
        stamp();
        super.sendError(sc);
    }

    @Override
    public void sendError(int sc, String msg) throws IOException {
        stamp();
        super.sendError(sc, msg);
    }

    @Override
    public void sendRedirect(String location) throws IOException {
        stamp();
        super.sendRedirect(location);
    }
}
