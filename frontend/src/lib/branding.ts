export interface OrganizationBranding { organizationName: string; primaryColor: string }

export function applyBrandColor(color: string) {
  if (!/^#[0-9a-fA-F]{6}$/.test(color)) return
  const root = document.documentElement
  const hex = color.slice(1)
  const channels = [0, 2, 4].map((i) => Number.parseInt(hex.slice(i, i + 2), 16))
  const rgb = channels.join(', ')
  const hover = channels.map((channel) => Math.round(channel * 0.82))
  root.style.setProperty('--mb-primary', color)
  root.style.setProperty('--mb-primary-rgb', rgb)
  root.style.setProperty('--mb-primary-hover', `#${hover.map((channel) => channel.toString(16).padStart(2, '0')).join('')}`)
}
