# Job Board Action Implementation Plan

**Goal:** Tách Bảng tuyển dụng sang cuối dòng theo thiết kế đã duyệt.
**Architecture:** Dùng Link với buttonVariants outline trong JobTable, cạnh JobRowMenu.
**Tech Stack:** Next.js, React, Tailwind.
**Spec:** ../specs/2026-12-01-job-board-action-design.md

- [x] Chuyển link khỏi Applicants; tạo nhóm flex có khoảng cách trước menu.
- [x] Chạy TypeScript và ESLint cho file sửa.
- [x] Kiểm tra trình duyệt: đúng vị trí, khoảng cách 8px, điều hướng đúng JD. Đặt min-width 1120px riêng cho bảng JD để cuộn ngang trên mobile.
