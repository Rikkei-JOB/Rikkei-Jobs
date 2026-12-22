import Link from "next/link"
import { notFound } from "next/navigation"
import { Construction, Home } from "lucide-react"
import { Button } from "@/app/components/ui/button"
import { findMenuItem, ROLE_MENU } from "@/config/menu"
import { ROLE_HOME, roleFromSlug } from "@/config/roles"

/**
 * NT-09: chỉ các mục menu (đúng 2 đoạn, ví dụ /staff/reports) là hợp lệ; đường dẫn khác trả 404 thật ngay khi định tuyến.
 * notFound() bên dưới không đủ: layout (app) là client component nên nó không chạy lúc server dựng HTML và URL lạ trả 200.
 * Trước đây là catch-all [...section], nhưng dynamicParams = false không áp cho catch-all; mọi mục menu đều 2 đoạn nên đổi sang [section].
 */
export const dynamicParams = false

/**
 * Chạy lúc build (Node). Trả đủ { role, section } của mọi vai trò, không dựa vào tham số cha:
 * - Next gọi hàm này một lần cho mỗi vai trò của layout cha. Nếu một vai trò trả mảng rỗng (mọi mục đã có trang thật,
 *   ví dụ hr), Next coi route thiếu tham số section và bỏ toàn bộ danh sách, kể cả /staff/reports, nên chúng 404.
 *   Kết quả trùng giữa các lần gọi được Next tự gộp.
 * - Mục đã có trang thật (thư mục tĩnh cùng tên) không sinh ở đây: trang thật được ưu tiên, và trả cả chúng
 *   làm Next bỏ fallback: false của route này (đường dẫn lạ lại trả 200).
 */
export async function generateStaticParams() {
  const { existsSync } = await import("node:fs")
  const { join } = await import("node:path")
  const appDir = join(process.cwd(), "src", "app", "(pages)", "(app)")
  return Object.values(ROLE_MENU)
    .flat()
    .map((item) => item.href.split("/").filter(Boolean))
    .filter(([slug, section, ...rest]) => section && rest.length === 0 && roleFromSlug(slug))
    .filter(([slug, section]) => !existsSync(join(appDir, slug, section)))
    .map(([role, section]) => ({ role, section }))
}

/**
 * Trang tạm cho mục menu chưa có trang thật (ví dụ /hr/interns). Task tính năng tạo
 * trang tĩnh tương ứng sẽ được ưu tiên hơn trang này.
 * Đường dẫn không có trong menu của vai trò → 404.
 */
export default async function SectionPlaceholderPage({
  params,
}: {
  params: Promise<{ role: string; section: string }>
}) {
  const { role: slug, section } = await params
  const role = roleFromSlug(slug)
  const item = role ? findMenuItem(role, `/${slug}/${section}`) : undefined
  if (!role || !item) notFound()

  return (
    <div className="ptit-page items-center py-8">
      <div className="ptit-surface relative w-full max-w-xl overflow-hidden px-6 py-12 text-center sm:px-10">
        <div
          aria-hidden="true"
          className="pointer-events-none absolute inset-x-0 top-0 h-28 bg-[radial-gradient(ellipse_at_top,#FFE4E6_0%,transparent_75%)]"
        />
        <div className="relative mx-auto mb-5 flex size-16 items-center justify-center rounded-2xl border border-[#FECDD3] bg-[#FFF1F2] text-primary">
          <Construction className="size-8" aria-hidden="true" />
        </div>
        <p className="ptit-eyebrow justify-center">PHÂN HỆ ĐANG HOÀN THIỆN</p>
        <h1 className="relative text-2xl font-extrabold text-heading">{item.label}</h1>
        <p className="relative mx-auto mt-3 max-w-md text-sm leading-relaxed text-muted-foreground">
          Đang phát triển. Chức năng này sẽ được tích hợp và mở khoá ở hạng mục nghiệp vụ tương ứng.
        </p>
        <div className="relative mt-7">
          <Button variant="outline" size="lg" render={<Link href={ROLE_HOME[role]} />} nativeButton={false}>
            <Home aria-hidden="true" />
            Về trang tổng quan
          </Button>
        </div>
      </div>
    </div>
  )
}
