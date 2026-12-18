/** Tạo liên kết tới trang khoá học trên LMS; trả null nếu chưa cấu hình mẫu địa chỉ. */
export function lmsCourseUrl(courseId: string): string | null {
  const template = process.env.NEXT_PUBLIC_LMS_COURSE_URL_TEMPLATE;
  if (!template || !template.includes("{courseId}")) return null;
  return template.replace("{courseId}", encodeURIComponent(courseId));
}
