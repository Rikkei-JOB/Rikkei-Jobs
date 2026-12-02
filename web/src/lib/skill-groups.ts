import type { Skill } from "@/interface/skill";

export const DEFAULT_SKILL_GROUP = "Khác";

/**
 * Gom danh mục kỹ năng theo nhóm, giữ nguyên thứ tự xuất hiện đầu tiên của nhóm
 * và thứ tự kỹ năng gốc trong danh mục.
 */
export function groupSkills(catalog: readonly Skill[]): [string, Skill[]][] {
  const map = new Map<string, Skill[]>();
  for (const skill of catalog) {
    const groupName = skill.group?.trim() || DEFAULT_SKILL_GROUP;
    const items = map.get(groupName);
    if (items) {
      items.push(skill);
    } else {
      map.set(groupName, [skill]);
    }
  }
  return Array.from(map.entries());
}
