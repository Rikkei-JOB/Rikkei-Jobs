"use client";

import { useState, type ReactNode } from "react";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { Menu } from "@base-ui/react/menu";
import { Popover } from "@base-ui/react/popover";
import { ChevronDown, LogOut, Menu as MenuIcon, X, type LucideIcon } from "lucide-react";
import type { NavGroup } from "@/config/menu";
import type { User } from "@/interface/auth";
import { SiteFooter } from "./site-footer";
import { BrandLogo } from "@/app/components/ui/brand-logo";
import { CompanyMark } from "@/app/components/company/company-mark";
import { useMyCompany } from "@/hooks/use-my-company";
import "./hr-shell.css";

/** Cấu hình khung làm việc dùng chung cho HR, cán bộ (Staff) và Mentor. */
export interface WorkShellConfig {
  home: string; // "/hr" | "/staff" | "/mentor"
  brandLabel: string;
  brandAria: string;
  navAria: string;
  accountAria: string;
  openMenuAria: string;
  closeMenuAria: string;
  mobileNavAria: string;
  mobileTitle: string;
  roleLine: string; // dòng phụ ở menu tài khoản
  fallbackName: string; // tên khi user.fullName rỗng
  contentId: string;
  groups: NavGroup[];
  accountLinks: { label: string; href: string; icon: LucideIcon }[]; // trước mục "Đăng xuất"
  showCompanyLogo?: boolean; // chỉ HR bật, hiện logo công ty ở chip tài khoản
}

// Trang chủ của khung chỉ sáng khi đúng đường dẫn, không sáng cho mọi trang con.
const selected = (pathname: string, href: string, home: string) =>
  pathname === href || (href !== home && pathname.startsWith(`${href}/`));

export function WorkShell({ user, children, onLogout, config }: { user: User; children: ReactNode; onLogout(): void; config: WorkShellConfig }) {
  const pathname = usePathname();
  return <div className="hr-shell hr-theme">
    <a className="hr-skip-link" href={`#${config.contentId}`}>Đến nội dung chính</a>
    <header className="hr-header"><div className="hr-topbar">
      <Link href={config.home} className="hr-brand" aria-label={config.brandAria}><BrandLogo height={26} /><span className="hr-brand-label">{config.brandLabel}</span></Link>
      <nav className="hr-desktop-nav" aria-label={config.navAria}>{config.groups.map(group => <DesktopGroup key={group.label} group={group} pathname={pathname} home={config.home} />)}</nav>
      <HeaderActions key={`${user.id}:${pathname}`} user={user} pathname={pathname} onLogout={onLogout} config={config} />
    </div></header>
    <main id={config.contentId} className="hr-main">{children}</main>
    <SiteFooter compact />
  </div>;
}

function DesktopGroup({ group, pathname, home }: { group: NavGroup; pathname: string; home: string }) {
  // Nhóm một mục hiển thị như liên kết thường (HR); nhóm nhiều mục là menu thả xuống.
  if (group.items.length === 1) {
    const item = group.items[0];
    return <Link href={item.href} className="hr-nav-link" aria-current={selected(pathname, item.href, home) ? "page" : undefined}>{item.label}</Link>;
  }
  const current = group.items.some(item => selected(pathname, item.href, home));
  return <Menu.Root>
    <Menu.Trigger className="hr-nav-link hr-nav-group" data-current={current ? "" : undefined}>{group.label}<ChevronDown size={16} aria-hidden="true" /></Menu.Trigger>
    <Menu.Portal><Menu.Positioner side="bottom" align="start" sideOffset={8} collisionPadding={16} className="hr-overlay hr-theme"><Menu.Popup className="hr-popup hr-account-popup">
      {group.items.map(item => <Menu.LinkItem key={item.href} render={<Link href={item.href} />} closeOnClick className="hr-menu-link" aria-current={selected(pathname, item.href, home) ? "page" : undefined}>{item.label}</Menu.LinkItem>)}
    </Menu.Popup></Menu.Positioner></Menu.Portal>
  </Menu.Root>;
}

function HeaderActions({ user, pathname, onLogout, config }: { user: User; pathname: string; onLogout(): void; config: WorkShellConfig }) {
  const [panel, setPanel] = useState<"account" | "navigation" | null>(null);
  const company = useMyCompany(Boolean(config.showCompanyLogo) && user.role === "HR", { refetchOnMount: false, retry: false });
  const logoUrl = company.data?.logoUrl ?? null;
  const name = user.fullName?.trim() || config.fallbackName;
  const companyName = company.data?.name ?? name;
  return <div className="hr-header-actions">
    <Menu.Root open={panel === "account"} onOpenChange={open => setPanel(open ? "account" : null)}>
      <Menu.Trigger className="hr-account" aria-label={config.accountAria}>{logoUrl ? <span className="hr-avatar hr-avatar-logo" aria-hidden="true"><CompanyMark name={companyName} logoUrl={logoUrl} size={32} /></span> : <span className="hr-avatar" aria-hidden="true">{name.split(/\s+/).slice(-2).map(part => part[0]).join("")}</span>}<span className="hr-account-name">{name}</span><ChevronDown size={16} aria-hidden="true" /></Menu.Trigger>
      <Menu.Portal><Menu.Positioner side="bottom" align="end" sideOffset={12} collisionPadding={16} className="hr-overlay hr-theme"><Menu.Popup className="hr-popup hr-account-popup">
        <div className="hr-account-info"><strong>{name}</strong><span>{config.roleLine}</span></div>
        {config.accountLinks.map(link => <Menu.LinkItem key={link.href} render={<Link href={link.href} />} closeOnClick className="hr-menu-link" aria-current={selected(pathname, link.href, config.home) ? "page" : undefined}><link.icon aria-hidden="true" />{link.label}</Menu.LinkItem>)}
        <Menu.Item onClick={onLogout} className="hr-menu-link"><LogOut aria-hidden="true" />Đăng xuất</Menu.Item>
      </Menu.Popup></Menu.Positioner></Menu.Portal>
    </Menu.Root>
    <Popover.Root open={panel === "navigation"} onOpenChange={open => setPanel(open ? "navigation" : null)}>
      <Popover.Trigger className="hr-icon-button hr-mobile-trigger" aria-label={config.openMenuAria}><MenuIcon aria-hidden="true" /></Popover.Trigger>
      <Popover.Portal><Popover.Positioner side="bottom" align="end" sideOffset={12} collisionPadding={16} className="hr-overlay hr-theme"><Popover.Popup className="hr-popup hr-mobile-nav">
        <div className="hr-panel-heading"><Popover.Title>{config.mobileTitle}</Popover.Title><Popover.Close className="hr-icon-button" aria-label={config.closeMenuAria}><X aria-hidden="true" /></Popover.Close></div>
        <nav aria-label={config.mobileNavAria}>{config.groups.map(group => <div key={group.label}>
          {group.items.length > 1 && <p className="hr-mobile-group">{group.label}</p>}
          {group.items.map(item => <Link key={item.href} href={item.href} onClick={() => setPanel(null)} className="hr-menu-link" aria-current={selected(pathname, item.href, config.home) ? "page" : undefined}><item.icon aria-hidden="true" />{item.label}</Link>)}
        </div>)}</nav>
      </Popover.Popup></Popover.Positioner></Popover.Portal>
    </Popover.Root>
  </div>;
}
