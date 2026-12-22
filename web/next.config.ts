import type { NextConfig } from "next";

const nextConfig: NextConfig = {
  ...(process.env.PLAYWRIGHT_TEST === "1" ? { devIndicators: false as const } : {}),
  distDir: process.env.PLAYWRIGHT_TEST === "1" ? ".next-playwright" : ".next",
  logging: { incomingRequests: { ignore: [/\/hr\/company\/google\/callback/, /\/evaluate\/[^/]+/] } },
  async headers() {
    const privateHeaders = [
      { key: "Cache-Control", value: "no-store" },
      { key: "Referrer-Policy", value: "no-referrer" },
      { key: "X-Robots-Tag", value: "noindex, nofollow" },
    ];
    return [
      { source: "/hr/company/google/callback", headers: privateHeaders },
      { source: "/evaluate/:path*", headers: privateHeaders },
    ];
  },
  /** NT-09: gói server tối thiểu (.next/standalone) cho image Docker; không ảnh hưởng `next dev`. */
  output: "standalone",
  /**
   * Trang chủ của ứng viên là trang chủ tìm việc "/"; trang việc làm chính là "/jobs".
   * Chuyển hướng ở server (307, tham số truy vấn được giữ nguyên) để chạy trước kiểm tra đăng nhập của layout (app).
   */
  async redirects() {
    return [{ source: "/candidate", destination: "/", permanent: false }];
  },
};
export default nextConfig;
