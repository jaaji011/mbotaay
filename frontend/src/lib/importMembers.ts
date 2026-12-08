import Papa from 'papaparse'
import { readSheet } from 'read-excel-file/browser'
import type { Language } from './i18n'

export interface ImportRow {
  line: number
  firstName: string
  lastName: string
  phone: string
  sex: string
  address: string
  profession: string
  category: string
  joinedOn: string
  notes: string
}

export type Field = Exclude<keyof ImportRow, 'line'>

export const FIELD_LABEL: Record<Field, Record<Language, string>> = {
  lastName: { fr: 'Nom', wo: 'Tur' },
  firstName: { fr: 'Prénom', wo: 'Tur wu njëkk' },
  phone: { fr: 'Téléphone', wo: 'Telefon' },
  sex: { fr: 'Sexe', wo: 'Sexe' },
  address: { fr: 'Adresse', wo: 'Adresse' },
  profession: { fr: 'Profession', wo: 'Liggey' },
  category: { fr: 'Catégorie', wo: 'Xeet' },
  joinedOn: { fr: "Date d'adhésion", wo: 'Bésu bokk' },
  notes: { fr: 'Notes', wo: 'Yeneen xibaar' },
}

/** En-têtes reconnus (insensibles à la casse, aux accents et à la ponctuation). */
const ALIASES: Record<Field, string[]> = {
  lastName: ['nom', 'nomdefamille', 'lastname', 'surname', 'tur'],
  firstName: ['prenom', 'prenoms', 'firstname', 'givenname', 'turwunjekk'],
  phone: ['telephone', 'tel', 'phone', 'numero', 'numerotelephone', 'mobile', 'portable', 'telefon'],
  sex: ['sexe', 'sex', 'genre', 'gender'],
  address: ['adresse', 'address', 'domicile', 'quartier', 'ker'],
  profession: ['profession', 'metier', 'activite', 'job', 'liggey'],
  category: ['categorie', 'category', 'groupe', 'type', 'xeet'],
  joinedOn: ['dateadhesion', 'dateadhsion', 'adhesion', 'joinedon', 'dateinscription', 'date', 'besubokk'],
  notes: ['notes', 'note', 'remarques', 'remarque', 'commentaire', 'commentaires', 'observations', 'yeneenxibaar'],
}

export const MAX_ROWS = 1000

const norm = (h: string) =>
  h.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase().replace(/[^a-z0-9]/g, '')

export interface ParsedFile {
  rows: ImportRow[]
  recognized: Field[]
  ignoredColumns: string[]
}

function cellToString(v: unknown): string {
  if (v === null || v === undefined) return ''
  if (v instanceof Date) return v.toISOString().slice(0, 10)
  return String(v).trim()
}

function build(matrix: unknown[][], language: Language): ParsedFile {
  if (matrix.length === 0) throw new Error(language === 'wo' ? 'Dencukaay bi amul dara.' : 'Le fichier est vide.')
  const headers = matrix[0].map((h) => cellToString(h))
  const colOf: Partial<Record<Field, number>> = {}
  const ignored: string[] = []
  headers.forEach((h, idx) => {
    const key = norm(h)
    const field = (Object.keys(ALIASES) as Field[]).find((f) => ALIASES[f].includes(key))
    if (field && colOf[field] === undefined) colOf[field] = idx
    else if (h) ignored.push(h)
  })
  const missing = (['lastName', 'firstName', 'phone'] as Field[]).filter((f) => colOf[f] === undefined)
  if (missing.length > 0) {
    throw new Error(
      language === 'wo'
        ? `Column yi war amul: ${missing.map((m) => FIELD_LABEL[m][language]).join(', ')}. Seetal ligne bu njëkk bi walla yeb modèle bi.`
        : `Colonne(s) obligatoire(s) introuvable(s) : ${missing.map((m) => FIELD_LABEL[m][language]).join(', ')}. Vérifiez la première ligne du fichier (ou téléchargez le modèle).`,
    )
  }
  const rows: ImportRow[] = []
  matrix.slice(1).forEach((cells, i) => {
    const get = (f: Field) => (colOf[f] === undefined ? '' : cellToString(cells[colOf[f]!]))
    const row: ImportRow = {
      line: i + 2,
      lastName: get('lastName'), firstName: get('firstName'), phone: get('phone'), sex: get('sex'),
      address: get('address'), profession: get('profession'), category: get('category'),
      joinedOn: get('joinedOn'), notes: get('notes'),
    }
  const empty = (Object.keys(FIELD_LABEL) as Field[]).every((f) => row[f] === '')
    if (!empty) rows.push(row)
  })
  if (rows.length === 0) throw new Error(language === 'wo' ? 'Amul ligne bu am xibaar ci suuf en-têtes yi.' : 'Aucune ligne de données trouvée sous les en-têtes.')
  if (rows.length > MAX_ROWS) {
    throw new Error(language === 'wo'
      ? `${rows.length} ligne: maksimum ${MAX_ROWS} ci import bu nekk. Xaaj dencukaay bi ci yeneen dencukaay.`
      : `${rows.length} lignes : maximum ${MAX_ROWS} par import. Découpez le fichier en plusieurs.`)
  }
  return { rows, recognized: (Object.keys(colOf) as Field[]), ignoredColumns: ignored }
}

export async function parseMembersFile(file: File, language: Language = 'fr'): Promise<ParsedFile> {
  const name = file.name.toLowerCase()
  if (name.endsWith('.xlsx')) {
    try {
      return build((await readSheet(file)) as unknown[][], language)
    } catch (e) {
      if (e instanceof Error && e.message.startsWith(language === 'wo' ? 'Column' : 'Colonne')) throw e
      if (e instanceof Error && (e.message.includes('vide') || e.message.includes('Aucune') || e.message.includes('maximum') || e.message.includes('Dencukaay') || e.message.includes('Amul'))) throw e
      throw new Error(language === 'wo'
        ? 'Mëneesul jàng fichier Excel bi. Denc ko waat ci .xlsx walla génne ko ci .csv.'
        : "Fichier Excel illisible. Réenregistrez-le au format .xlsx depuis Excel, ou exportez-le en .csv.")
    }
  }
  if (name.endsWith('.csv') || name.endsWith('.txt')) {
    const text = (await file.text()).replace(/^﻿/, '')
    const res = Papa.parse<string[]>(text, { skipEmptyLines: true })
    return build(res.data, language)
  }
  throw new Error(language === 'wo'
    ? 'Format bii mëneesuko jëfandikoo: jëfandikool .xlsx walla .csv.'
    : 'Format non pris en charge : utilisez un fichier .xlsx ou .csv (un .xls ancien doit être réenregistré en .xlsx).')
}

/** Modèle CSV (séparateur « ; » et BOM UTF-8 pour s'ouvrir correctement dans Excel en français). */
export function templateCsv(language: Language = 'fr'): string {
  const head = (Object.keys(FIELD_LABEL) as Field[]).map((field) => FIELD_LABEL[field][language]).join(';')
  const ex = 'Diop;Awa;77 123 45 67;F;Médina, Dakar;Commerçante;Fondatrice;2025-01-15;'
  return '﻿' + head + '\n' + ex + '\n'
}

export function downloadText(filename: string, content: string, mime = 'text/csv;charset=utf-8') {
  const url = URL.createObjectURL(new Blob([content], { type: mime }))
  const a = document.createElement('a')
  a.href = url
  a.download = filename
  a.click()
  URL.revokeObjectURL(url)
}
