import Link from "next/link";
import type { ReactNode } from "react";
import { BrandLogo } from "@/app/components/ui/brand-logo";

/**
 * NT-09: khung chung cho trang 404 và trang lỗi: logo về trang chủ, mã lớn, tiêu đề, giải thích và hành động tiếp theo.
 * Không phụ thuộc đăng nhập hay dữ liệu API, để vẫn hiện được khi backend không phản hồi.
 */
export function StatusPage({
  code,
  title,
  description,
  actions,
  footnote,
}: {
  code: string;
  title: string;
  description: ReactNode;
  actions: ReactNode;
  footnote?: ReactNode;
}) {
  return (
    <main className="flex min-h-dvh flex-col bg-[#F6F7FA] px-4 py-6 sm:px-8">
      <Link href="/" aria-label="Rikkei Jobs - Trang chủ" className="inline-flex w-fit rounded-md focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-[#B4232D]">
        <BrandLogo height={28} />
      </Link>
      <section className="mx-auto my-auto flex w-full max-w-xl flex-col items-center py-12 text-center" aria-labelledby="status-title">
        <p className="text-6xl font-bold tracking-tight text-[#B4232D] sm:text-7xl" aria-hidden="true">
          {code}
        </p>
        <h1 id="status-title" className="mt-4 text-2xl font-bold text-[#18233A] sm:text-3xl">
          {title}
        </h1>
        <div className="mt-3 text-base leading-relaxed text-[#334155]">{description}</div>
        <div className="mt-8 flex flex-wrap items-center justify-center gap-3">{actions}</div>
        {footnote ? <div className="mt-6 text-sm text-[#64748B]">{footnote}</div> : null}
      </section>
    </main>
  );
}

/** Link mang hình dạng nút (cùng kích thước vùng bấm ≥ 44px với Button size lg). */
export function StatusLink({ href, children, primary = false }: { href: string; children: ReactNode; primary?: boolean }) {
  return (
    <Link
      href={href}
      className={
        primary
          ? "inline-flex min-h-11 items-center justify-center rounded-xl bg-[#B4232D] px-6 py-2.5 text-sm font-bold text-white shadow-2xs transition-colors hover:bg-[#941C25] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#B4232D]"
          : "inline-flex min-h-11 items-center justify-center rounded-xl border border-[#CBD5E1] bg-white px-6 py-2.5 text-sm font-bold text-[#051A53] shadow-2xs transition-colors hover:border-[#B4232D]/40 hover:bg-[#FFF1F2] hover:text-[#B4232D] focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#B4232D]"
      }
    >
      {children}
    </Link>
  );
}
