import type { Metadata } from "next";
import Link from "next/link";

export const metadata: Metadata = {
  title: "Chính sách bảo mật / Privacy Policy | Rikkei Jobs",
  description:
    "Chính sách bảo mật dữ liệu và sử dụng Google API Services User Data của nền tảng Rikkei Jobs.",
};

const UPDATED_AT = "31/12/2026";
const SUPPORT_EMAIL = "support@rikkeijobs.edu.vn";

export default function PrivacyPolicyPage() {
  return (
    <div className="mx-auto max-w-[960px] px-4 py-8 sm:px-6 sm:py-12">
      <article className="space-y-8 rounded-xl border border-[var(--surface-border)] bg-white p-5 shadow-[0_2px_8px_rgb(15_23_42/0.04)] sm:p-8">
        <header className="space-y-4 border-b border-[var(--surface-border)] pb-6">
          <p className="text-xs font-semibold tracking-[0.1em] text-[var(--brand)] uppercase">
            Rikkei Jobs · Legal
          </p>
          <h1 className="text-2xl font-bold text-heading sm:text-[30px] sm:leading-10">
            Chính sách bảo mật / Privacy Policy
          </h1>
          <p className="text-sm text-[var(--text-muted)]">
            Cập nhật lần cuối / Last updated: {UPDATED_AT}
          </p>
          <nav aria-label="Chọn ngôn ngữ chính sách bảo mật" className="flex flex-wrap gap-3 pt-1">
            <a
              href="#en"
              className="inline-flex min-h-11 items-center rounded-lg border border-[var(--surface-border)] px-4 text-sm font-medium text-heading transition-colors hover:border-[var(--brand)] hover:text-[var(--brand)] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--brand)]"
            >
              English Version (Google OAuth)
            </a>
            <a
              href="#vi"
              className="inline-flex min-h-11 items-center rounded-lg border border-[var(--surface-border)] px-4 text-sm font-medium text-heading transition-colors hover:border-[var(--brand)] hover:text-[var(--brand)] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[var(--brand)]"
            >
              Phiên bản Tiếng Việt
            </a>
          </nav>
        </header>

        <section id="en" lang="en" className="space-y-6 text-base leading-6 text-[var(--body)]">
          <h2 className="text-xl font-semibold text-heading">
            Privacy Policy (English)
          </h2>

          <p>
            Rikkei Jobs (&ldquo;we&rdquo;, &ldquo;our&rdquo;, or &ldquo;the Platform&rdquo;)
            operates at <strong>https://rikkei-jobs.duckdns.org</strong> to connect students and
            verified IT candidates with employers for job applications, competency evaluations, and
            interview scheduling. This Privacy Policy explains what information we collect, how we
            use and protect it, and your rights—including how we handle data received from Google
            APIs.
          </p>

          <div className="space-y-2.5">
            <h3 className="text-lg font-semibold text-heading">1. Data We Collect</h3>
            <ul className="list-disc space-y-2 pl-5">
              <li>
                <strong>Account &amp; Profile Data:</strong> Full name, email address, phone
                number, role (candidate, HR, mentor, staff, admin), company details, CVs,
                application history, education, skills, and evaluation records submitted on the
                Platform or synchronized from connected training systems (LMS, exam records, IOC
                internships).
              </li>
              <li>
                <strong>Google Sign-In Data (HR accounts):</strong> When an employer
                representative signs in or requests registration via Google Identity Services, we
                receive their verified Google email address and unique Google subject identifier (
                <code>sub</code>) solely for authentication and account approval.
              </li>
              <li>
                <strong>Google Meet OAuth Data (per-company connection):</strong> When an
                authorized HR user voluntarily connects a company recruitment Google account at{" "}
                <code>/hr/company/google</code>, we request only the following OAuth 2.0 scopes:
                <ul className="mt-2 list-disc space-y-1 pl-5 text-sm sm:text-base">
                  <li>
                    <code>openid</code> and <code>email</code> — to identify and verify the
                    connected Google recruitment account (<code>email_verified</code> must be true).
                  </li>
                  <li>
                    <code>https://www.googleapis.com/auth/meetings.space.created</code> — to
                    create, configure, and retrieve metadata for Google Meet meeting spaces
                    specifically created by Rikkei Jobs for scheduled interviews.
                  </li>
                </ul>
              </li>
              <li>
                <strong>Data We Do NOT Access:</strong> Rikkei Jobs does not request access to
                Gmail messages, Google Drive files, Google Calendar events, Google Contacts, or
                Google Meet spaces that were not created through the Platform.
              </li>
            </ul>
          </div>

          <div className="space-y-2.5">
            <h3 className="text-lg font-semibold text-heading">2. How We Use Collected Data</h3>
            <ul className="list-disc space-y-2 pl-5">
              <li>Authenticate users and enforce role-based access control across the Platform.</li>
              <li>
                Generate Google Meet links automatically when a candidate confirms an interview slot
                offered by the connected company&apos;s HR team.
              </li>
              <li>
                Deliver transactional recruitment notifications (application status, interview
                invitations, meeting links, and offers).
              </li>
              <li>Maintain audit logs for security, troubleshooting, and access accountability.</li>
            </ul>
            <p>
              We do <strong>not</strong> sell, rent, or transfer Google user data to advertisers,
              data brokers, or any unauthorized third parties, and we do not use Google user data
              to train artificial intelligence or machine learning models.
            </p>
          </div>

          <div className="space-y-2.5">
            <h3 className="text-lg font-semibold text-heading">
              3. Google API Services User Data Policy (Limited Use)
            </h3>
            <p>
              Rikkei Jobs&apos; use and transfer to any other app of information received from Google
              APIs will adhere to the{" "}
              <a
                href="https://developers.google.com/terms/api-services-user-data-policy"
                target="_blank"
                rel="noopener noreferrer"
                className="font-medium text-[var(--brand)] underline underline-offset-4 hover:text-[var(--brand-hover)]"
              >
                Google API Services User Data Policy
              </a>
              , including the Limited Use requirements.
            </p>
          </div>

          <div className="space-y-2.5">
            <h3 className="text-lg font-semibold text-heading">
              4. Data Storage, Security &amp; Encryption
            </h3>
            <ul className="list-disc space-y-2 pl-5">
              <li>
                All traffic between browsers, the Platform, and Google APIs is transmitted over
                encrypted HTTPS (TLS).
              </li>
              <li>
                OAuth client secrets, PKCE verifiers, and company refresh tokens are encrypted at
                rest using <strong>AES-256-GCM</strong> with per-record nonces and associated data;
                encryption keys are stored separately from the database.
              </li>
              <li>
                Authorization codes, OAuth tokens, and secrets are excluded from application logs,
                URLs after callback processing, and audit records.
              </li>
              <li>
                Each company&apos;s Google Meet connection is strictly isolated by company ID and
                can only be used to create interview rooms for that company&apos;s authorized
                recruitment workflows.
              </li>
            </ul>
          </div>

          <div className="space-y-2.5">
            <h3 className="text-lg font-semibold text-heading">
              5. Data Retention, Revocation &amp; Deletion
            </h3>
            <p>
              We retain Google OAuth credentials only while the company keeps its Google Meet
              integration connected. You can revoke access and delete stored credentials at any
              time:
            </p>
            <ul className="list-disc space-y-2 pl-5">
              <li>
                <strong>Inside Rikkei Jobs:</strong> An HR user of the company can go to{" "}
                <code>/hr/company/google</code> and click <strong>Ngắt kết nối</strong>{" "}
                (Disconnect). This immediately deletes the stored refresh credential from our
                database. Previously confirmed interview links remain intact for participants.
              </li>
              <li>
                <strong>From Your Google Account:</strong> You may revoke Rikkei Jobs&apos; access
                at any time via{" "}
                <a
                  href="https://myaccount.google.com/permissions"
                  target="_blank"
                  rel="noopener noreferrer"
                  className="font-medium text-[var(--brand)] underline underline-offset-4 hover:text-[var(--brand-hover)]"
                >
                  Google Account Permissions
                </a>
                .
              </li>
              <li>
                <strong>Full Data Deletion Request:</strong> Email{" "}
                <a
                  href={`mailto:${SUPPORT_EMAIL}`}
                  className="font-medium text-[var(--brand)] underline underline-offset-4 hover:text-[var(--brand-hover)]"
                >
                  {SUPPORT_EMAIL}
                </a>{" "}
                to request deletion of your account or personal data.
              </li>
            </ul>
          </div>

          <div className="space-y-2.5">
            <h3 className="text-lg font-semibold text-heading">
              6. Changes &amp; Contact Information
            </h3>
            <p>
              We may update this Privacy Policy from time to time; updates will be posted on this
              page with a revised date. For privacy questions or data requests, please contact:
            </p>
            <ul className="list-disc space-y-1 pl-5">
              <li>
                Email:{" "}
                <a
                  href={`mailto:${SUPPORT_EMAIL}`}
                  className="font-medium text-[var(--brand)] underline underline-offset-4 hover:text-[var(--brand-hover)]"
                >
                  {SUPPORT_EMAIL}
                </a>
              </li>
              <li>Phone: 024 3756 2186</li>
              <li>
                Address: Rikkei Technology Building &amp; Innovation Center, Hanoi &amp; Ho Chi
                Minh City, Vietnam
              </li>
            </ul>
          </div>
        </section>

        <hr className="border-[var(--surface-border)]" />

        <section id="vi" className="space-y-6 text-base leading-6 text-[var(--body)]">
          <h2 className="text-xl font-semibold text-heading">
            Chính sách bảo mật (Tiếng Việt)
          </h2>

          <p>
            Nền tảng <strong>Rikkei Jobs</strong> (<strong>https://rikkei-jobs.duckdns.org</strong>)
            kết nối học viên, ứng viên IT với doanh nghiệp tuyển dụng thông qua hồ sơ năng lực, quy
            trình ứng tuyển, đánh giá và đặt lịch phỏng vấn. Chính sách này mô tả cách chúng tôi thu
            thập, sử dụng, bảo mật và cho phép bạn kiểm soát dữ liệu — bao gồm dữ liệu nhận từ các
            API của Google.
          </p>

          <div className="space-y-2.5">
            <h3 className="text-lg font-semibold text-heading">1. Dữ liệu chúng tôi thu thập</h3>
            <ul className="list-disc space-y-2 pl-5">
              <li>
                <strong>Tài khoản và hồ sơ tuyển dụng:</strong> Họ tên, email, số điện thoại, vai
                trò (ứng viên, HR, mentor, cán bộ, quản trị), thông tin doanh nghiệp, CV, lịch sử
                ứng tuyển, học vấn, kỹ năng và phiếu đánh giá trên hệ thống hoặc đồng bộ từ LMS,
                khảo thí và thực tập IOC.
              </li>
              <li>
                <strong>Đăng nhập bằng Google (tài khoản HR):</strong> Khi HR đăng nhập hoặc gửi
                yêu cầu đăng ký qua Google, chúng tôi chỉ lấy email đã xác minh và mã định danh
                Google (<code>sub</code>) để xác thực tài khoản và xét duyệt doanh nghiệp.
              </li>
              <li>
                <strong>Kết nối Google Meet doanh nghiệp:</strong> Khi HR chủ động kết nối tài
                khoản tuyển dụng tại <code>/hr/company/google</code>, ứng dụng chỉ yêu cầu 3 quyền
                (scopes):
                <ul className="mt-2 list-disc space-y-1 pl-5 text-sm sm:text-base">
                  <li>
                    <code>openid</code> và <code>email</code> — xác minh danh tính và email của tài
                    khoản Google tuyển dụng.
                  </li>
                  <li>
                    <code>https://www.googleapis.com/auth/meetings.space.created</code> — tạo, cấu
                    hình và đọc thông tin các phòng Google Meet do chính Rikkei Jobs tạo cho lịch
                    phỏng vấn.
                  </li>
                </ul>
              </li>
              <li>
                <strong>Không truy cập ngoài phạm vi:</strong> Rikkei Jobs không đọc Gmail, Google
                Drive, Google Calendar, danh bạ hay các phòng họp không do nền tảng tạo.
              </li>
            </ul>
          </div>

          <div className="space-y-2.5">
            <h3 className="text-lg font-semibold text-heading">2. Mục đích sử dụng dữ liệu</h3>
            <ul className="list-disc space-y-2 pl-5">
              <li>Xác thực đăng nhập và phân quyền sử dụng trên hệ thống.</li>
              <li>
                Tự động tạo đường dẫn phòng Google Meet khi ứng viên xác nhận khung giờ phỏng vấn
                của doanh nghiệp đã kết nối.
              </li>
              <li>Gửi thông báo nghiệp vụ tuyển dụng (trạng thái đơn, lịch phỏng vấn, đề nghị).</li>
              <li>Ghi nhận nhật ký vận hành phục vụ bảo mật và đối soát truy cập.</li>
            </ul>
            <p>
              Chúng tôi <strong>không</strong> bán, cho thuê hoặc chia sẻ dữ liệu người dùng Google
              cho bên quảng cáo hay bên thứ ba không được ủy quyền, và không dùng dữ liệu Google để
              huấn luyện mô hình AI/ML.
            </p>
          </div>

          <div className="space-y-2.5">
            <h3 className="text-lg font-semibold text-heading">
              3. Tuân thủ Google API Services User Data Policy
            </h3>
            <p>
              Việc Rikkei Jobs sử dụng và chuyển giao thông tin nhận được từ Google API tuân thủ{" "}
              <a
                href="https://developers.google.com/terms/api-services-user-data-policy"
                target="_blank"
                rel="noopener noreferrer"
                className="font-medium text-[var(--brand)] underline underline-offset-4 hover:text-[var(--brand-hover)]"
              >
                Chính sách dữ liệu người dùng của Dịch vụ Google API
              </a>
              , bao gồm các yêu cầu về Sử dụng có giới hạn (Limited Use).
            </p>
          </div>

          <div className="space-y-2.5">
            <h3 className="text-lg font-semibold text-heading">4. Lưu trữ và bảo mật</h3>
            <ul className="list-disc space-y-2 pl-5">
              <li>Toàn bộ kết nối giữa trình duyệt, nền tảng và Google đều mã hóa HTTPS (TLS).</li>
              <li>
                Client secret, PKCE verifier và refresh token của công ty được mã hóa bằng{" "}
                <strong>AES-256-GCM</strong> trước khi lưu cơ sở dữ liệu; khóa mã hóa được giữ tách
                biệt ngoài DB.
              </li>
              <li>
                Mã ủy quyền, token và secret không được ghi vào log ứng dụng hay giữ lại trên thanh
                địa chỉ trình duyệt sau callback.
              </li>
              <li>
                Kết nối Google Meet được cô lập riêng theo từng công ty; một tài khoản Google chỉ
                liên kết với một công ty đang hoạt động tại một thời điểm.
              </li>
            </ul>
          </div>

          <div className="space-y-2.5">
            <h3 className="text-lg font-semibold text-heading">
              5. Thu hồi quyền và xóa dữ liệu
            </h3>
            <ul className="list-disc space-y-2 pl-5">
              <li>
                <strong>Trên Rikkei Jobs:</strong> HR vào <code>/hr/company/google</code> và bấm{" "}
                <strong>Ngắt kết nối</strong> để xóa ngay thông tin xác thực lưu cục bộ. Các link
                phỏng vấn đã xác nhận trước đó không tự bị vô hiệu hóa.
              </li>
              <li>
                <strong>Trên tài khoản Google:</strong> Thu hồi quyền bất kỳ lúc nào tại{" "}
                <a
                  href="https://myaccount.google.com/permissions"
                  target="_blank"
                  rel="noopener noreferrer"
                  className="font-medium text-[var(--brand)] underline underline-offset-4 hover:text-[var(--brand-hover)]"
                >
                  Quyền ứng dụng tài khoản Google
                </a>
                .
              </li>
              <li>
                <strong>Yêu cầu xóa dữ liệu tài khoản:</strong> Gửi email tới{" "}
                <a
                  href={`mailto:${SUPPORT_EMAIL}`}
                  className="font-medium text-[var(--brand)] underline underline-offset-4 hover:text-[var(--brand-hover)]"
                >
                  {SUPPORT_EMAIL}
                </a>
                .
              </li>
            </ul>
          </div>

          <div className="space-y-2.5">
            <h3 className="text-lg font-semibold text-heading">6. Liên hệ</h3>
            <ul className="list-disc space-y-1 pl-5">
              <li>
                Email:{" "}
                <a
                  href={`mailto:${SUPPORT_EMAIL}`}
                  className="font-medium text-[var(--brand)] underline underline-offset-4 hover:text-[var(--brand-hover)]"
                >
                  {SUPPORT_EMAIL}
                </a>
              </li>
              <li>Điện thoại: 024 3756 2186</li>
              <li>
                Địa chỉ: Tòa nhà công nghệ Rikkei &amp; Trung tâm Đổi mới Sáng tạo, Hà Nội &amp;
                TP. Hồ Chí Minh
              </li>
            </ul>
          </div>
        </section>

        <footer className="border-t border-[var(--surface-border)] pt-6">
          <Link
            href="/"
            className="inline-flex min-h-11 items-center text-sm font-medium text-[var(--brand)] underline underline-offset-4 hover:text-[var(--brand-hover)]"
          >
            ← Về trang chủ Rikkei Jobs
          </Link>
        </footer>
      </article>
    </div>
  );
}
