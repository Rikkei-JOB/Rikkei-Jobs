import { redirect } from "next/navigation";

/** Trang Quản trị gộp tab cũ của NT-12; nay mỗi mục là một trang trong khung quản trị. Giữ đường dẫn cho liên kết cũ. */
export default function AdminSettingsPage() {
  redirect("/admin/skills");
}
