"use client";
import { Search } from "lucide-react";
import { Button } from "@/app/components/ui/button";

export function RecruitmentListSearch({ value, label, placeholder, onSearch }: {
  value: string; label: string; placeholder: string; onSearch(value: string): void;
}) {
  return <form role="search" aria-label={label} className="min-w-0 flex-1 basis-[280px]" onSubmit={event => {
    event.preventDefault(); onSearch(String(new FormData(event.currentTarget).get("q") ?? "").trim());
  }}>
    <label className="block text-sm font-medium" htmlFor="recruitment-search">{label}</label>
    <div className="mt-2 flex gap-2"><input key={value} id="recruitment-search" name="q" type="search" defaultValue={value} maxLength={200} placeholder={placeholder}
      className="mt-0! min-h-11 min-w-0 flex-1 rounded-lg border border-input bg-background px-3 py-2 text-base sm:text-sm" />
      <Button type="submit" variant="outline"><Search size={16} aria-hidden="true" /><span>Tìm kiếm</span></Button></div>
  </form>;
}
