#!/usr/bin/env node
/**
 * ERP KnowledgeBundle build entry.
 *
 * Declarative content and ERP static collectors live in knowledge-bundle.config.mjs;
 * extraction, sanitization, coverage gates and language gates are provided by
 * @cxl-ai/knowledge-bundle-cli.
 */
import { createHash } from 'node:crypto'
import { existsSync } from 'node:fs'
import { mkdir, readFile, readdir, rm, writeFile } from 'node:fs/promises'
import { createRequire } from 'node:module'
import path from 'node:path'
import { fileURLToPath, pathToFileURL } from 'node:url'
import { gzipSync } from 'node:zlib'
import config from './knowledge-bundle.config.mjs'

const __dirname = path.dirname(fileURLToPath(import.meta.url))
const ROOT = path.resolve(__dirname, '..')

function kitPackageEntryCandidates(kitDir) {
  return [
    path.join(kitDir, 'packages/knowledge-bundle-cli/src/index.mjs'),
    path.join(kitDir, 'src/index.mjs'),
    path.join(kitDir, 'node_modules/@cxl-ai/knowledge-bundle-cli/src/index.mjs'),
  ]
}

function findEntryInDir(kitDir) {
  return kitPackageEntryCandidates(kitDir).find((candidate) => existsSync(candidate)) ?? null
}

function resolveCliEntry() {
  const configured = process.env.CXL_AI_COPILOT_KIT_DIR?.trim()
  if (configured) {
    const kitDir = path.resolve(configured)
    const entry = findEntryInDir(kitDir)
    if (!entry) {
      throw new Error(
        `CXL_AI_COPILOT_KIT_DIR=${kitDir} does not contain @cxl-ai/knowledge-bundle-cli`,
      )
    }
    return { entry, source: 'CXL_AI_COPILOT_KIT_DIR' }
  }
  try {
    const resolved = createRequire(import.meta.url).resolve('@cxl-ai/knowledge-bundle-cli')
    return { entry: resolved, source: 'node_modules' }
  } catch {
    // Fall through to local sibling kit checkout.
  }
  const kitDirs = [
    path.resolve(ROOT, '..', 'cxl-ai-copilot-kit'),
    path.resolve(ROOT, '..', '..', 'cxl-ai-copilot-kit'),
  ]
  for (const kitDir of kitDirs) {
    const entry = findEntryInDir(kitDir)
    if (entry) return { entry, source: kitDir }
  }
  throw new Error(
    'Cannot resolve @cxl-ai/knowledge-bundle-cli. Install it in node_modules or set CXL_AI_COPILOT_KIT_DIR.',
  )
}

function sha256(text) {
  return createHash('sha256').update(text, 'utf8').digest('hex')
}

function stableCompare(a, b) {
  return a < b ? -1 : a > b ? 1 : 0
}

async function loadSpecTitles(rootDir) {
  const dir = path.join(rootDir, 'docs/product-specs')
  const entries = await readdir(dir, { withFileTypes: true }).catch(() => [])
  const titles = new Map()
  for (const entry of entries) {
    if (!entry.isFile() || !entry.name.endsWith('.md') || entry.name === 'index.md') continue
    const raw = await readFile(path.join(dir, entry.name), 'utf8')
    const title = /^#\s+(.+)$/m.exec(raw)?.[1]?.trim()
    if (title) titles.set(entry.name.replace(/\.md$/, ''), title)
  }
  return titles
}

function toErpBundle(bundle, specTitles) {
  const unsupported = bundle.unsupported.map((item) => {
    if (item.docTitle != null) return item
    // shortcut: library omits docTitle for spec-derived items; remove when CLI emits it, upgrade after kit fix.
    const docId = [...specTitles.keys()]
      .filter((id) => item.id.startsWith(`${id}-`))
      .sort((a, b) => b.length - a.length)[0]
    return { ...item, docTitle: specTitles.get(docId) ?? '' }
  })
  return {
    schemaVersion: bundle.schemaVersion,
    version: bundle.version,
    generator: bundle.generator,
    chunks: bundle.chunks.map((chunk) => ({
      id: chunk.id,
      docId: chunk.docId,
      docTitle: chunk.docTitle,
      sectionId: chunk.sectionId,
      sectionTitle: chunk.sectionTitle,
      module: chunk.module,
      source: chunk.source,
      priority: chunk.priority,
      content: chunk.content,
    })),
    routes: bundle.routes.map((route) => ({
      path: route.path,
      title: route.title,
      module: route.module,
      roles: [...new Set(route.roles ?? route.authorities ?? [])].sort(stableCompare),
      dynamic: Boolean(route.dynamic),
    })),
    glossary: bundle.glossary,
    unsupported,
    guards: bundle.guards,
  }
}

async function main() {
  const { entry, source } = resolveCliEntry()
  const cli = await import(pathToFileURL(entry).href)
  if (typeof cli.buildKnowledgeBundleArtifacts !== 'function') {
    throw new Error(`Invalid knowledge-bundle-cli module: ${entry}`)
  }
  const artifacts = await cli.buildKnowledgeBundleArtifacts(config, ROOT)
  // @cxl-ai/knowledge-bundle-cli emits generic route.authorities/audience fields;
  // KnowledgeBundleLoader expects ERP route.roles/dynamic and no audience field.
  const bundle = toErpBundle(artifacts.bundle, await loadSpecTitles(ROOT))
  const payloadText = JSON.stringify(bundle)
  const compressed = gzipSync(Buffer.from(payloadText, 'utf8'), { level: 9, mtime: 0 })

  const outDir = artifacts.outDir
  await rm(outDir, { recursive: true, force: true })
  await mkdir(outDir, { recursive: true })
  await writeFile(path.join(outDir, 'knowledge-bundle.json.gz'), compressed)
  const manifest = {
    version: bundle.version,
    generator: bundle.generator,
    bundleFile: 'knowledge-bundle.json.gz',
    chunkCount: bundle.chunks.length,
    helpDocCount: artifacts.manifest.helpDocCount,
    specDocCount: artifacts.manifest.specDocCount,
    routeCount: bundle.routes.length,
    glossaryCount: bundle.glossary.length,
    unsupportedCount: bundle.unsupported.length,
    guardCount: bundle.guards.length,
    bundleBytes: compressed.length,
    payloadBytes: Buffer.byteLength(payloadText, 'utf8'),
    sha256: sha256(payloadText),
  }
  const manifestText = JSON.stringify(manifest, null, 2) + '\n'
  await writeFile(path.join(outDir, 'manifest.json'), manifestText, 'utf8')

  console.log(`KnowledgeBundle written to ${path.relative(ROOT, outDir)}`)
  console.log(`cli=${source} (${entry})`)
  console.log(
    `chunks=${bundle.chunks.length} helpDocs=${manifest.helpDocCount} specDocs=${manifest.specDocCount} routes=${manifest.routeCount} glossary=${manifest.glossaryCount} unsupported=${manifest.unsupportedCount} guards=${manifest.guardCount}`,
  )
  console.log(`bundleBytes=${compressed.length} payloadBytes=${manifest.payloadBytes}`)
  console.log(`manifest.sha256=${sha256(manifestText)}`)
}

main().catch((error) => {
  console.error(error)
  process.exit(1)
})
