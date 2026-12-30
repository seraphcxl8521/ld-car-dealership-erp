#!/usr/bin/env node
/**
 * Deterministically parses the V1 baseline SQL and generates docs/generated/db-schema.md.
 * No database (H2/MySQL) or Maven runtime is required. Do not hand-edit the generated document.
 */
import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const repoRoot = path.resolve(__dirname, '..');
const sourceRelative = 'backend/erp-bootstrap/src/main/resources/db/init/common/V1__init_schema.sql';
const sourcePath = path.join(repoRoot, sourceRelative);
const outputPath = path.join(repoRoot, 'docs/generated/db-schema.md');

const PREFIX_ORDER = [
  'plt_', 'sys_', 'mst_', 'apr_', 'veh_', 'sal_', 'crm_', 'fin_',
  'ext_', 'aft_', 'ana_', 'hr_',
];

function prefixRank(tableName) {
  for (let i = 0; i < PREFIX_ORDER.length; i += 1) {
    if (tableName.startsWith(PREFIX_ORDER[i])) {
      return i;
    }
  }
  return PREFIX_ORDER.length;
}

function splitTopLevelColumns(body) {
  const parts = [];
  let current = '';
  let depth = 0;
  let inSingleQuote = false;
  let inBacktick = false;
  let inLineComment = false;
  for (let i = 0; i < body.length; i += 1) {
    const ch = body[i];
    const next = body[i + 1];
    if (inLineComment) {
      if (ch === '\n') {
        inLineComment = false;
      }
      continue;
    }
    if (!inSingleQuote && !inBacktick && ch === '-' && next === '-') {
      inLineComment = true;
      i += 1;
      continue;
    }
    if (ch === "'" && !inBacktick) {
      inSingleQuote = !inSingleQuote;
      current += ch;
      continue;
    }
    if (ch === '`' && !inSingleQuote) {
      inBacktick = !inBacktick;
      current += ch;
      continue;
    }
    if (!inSingleQuote && !inBacktick) {
      if (ch === '(') {
        depth += 1;
      } else if (ch === ')') {
        depth -= 1;
      }
      if (ch === ',' && depth === 0) {
        if (current.trim()) {
          parts.push(current.trim());
        }
        current = '';
        continue;
      }
    }
    current += ch;
  }
  if (current.trim()) {
    parts.push(current.trim());
  }
  return parts;
}

function findMatchingParen(source, openIndex) {
  let depth = 0;
  let inSingleQuote = false;
  let inBacktick = false;
  for (let i = openIndex; i < source.length; i += 1) {
    const ch = source[i];
    if (ch === "'" && !inBacktick) {
      inSingleQuote = !inSingleQuote;
      continue;
    }
    if (ch === '`' && !inSingleQuote) {
      inBacktick = !inBacktick;
      continue;
    }
    if (inSingleQuote || inBacktick) {
      continue;
    }
    if (ch === '(') {
      depth += 1;
    } else if (ch === ')') {
      depth -= 1;
      if (depth === 0) {
        return i;
      }
    }
  }
  throw new Error('Unbalanced parentheses in CREATE TABLE statement');
}

function parseColumnList(raw) {
  return raw.split(',').map((item) => item.trim().replace(/^`|`$/g, '')).filter(Boolean);
}

function parseIndexDefinition(part) {
  const match = part.match(/^(?:(UNIQUE)\s+)?(?:KEY|INDEX)\s+`?([A-Za-z0-9_]+)`?\s*\(([^)]*)\)/i);
  if (!match) {
    return null;
  }
  return {
    kind: match[1] ? 'UNIQUE INDEX' : 'INDEX',
    name: match[2],
    columns: parseColumnList(match[3]),
  };
}

function parseTables(sql) {
  const clean = sql
    .split('\n')
    .map((line) => line.replace(/^\s*--.*$/, ''))
    .join('\n');
  const tables = [];
  const tableByName = new Map();
  const regex = /CREATE\s+TABLE\s+(?:IF\s+NOT\s+EXISTS\s+)?`?([A-Za-z0-9_]+)`?\s*\(/gi;
  let match;
  while ((match = regex.exec(clean)) !== null) {
    const tableName = match[1];
    const openIndex = regex.lastIndex - 1;
    const closeIndex = findMatchingParen(clean, openIndex);
    const body = clean.slice(openIndex + 1, closeIndex);
    const tail = clean.slice(closeIndex + 1);
    const tailEnd = tail.indexOf(';');
    const options = (tailEnd >= 0 ? tail.slice(0, tailEnd) : tail).trim();
    const tableCommentMatch = options.match(/COMMENT\s*=\s*'((?:[^']|'')*)'/i);
    const engineMatch = options.match(/ENGINE\s*=\s*([A-Za-z0-9_]+)/i);
    const charsetMatch = options.match(/(?:DEFAULT\s+)?CHARSET\s*=\s*([A-Za-z0-9_]+)/i);
    const collateMatch = options.match(/COLLATE\s*=\s*([A-Za-z0-9_]+)/i);
    const columns = [];
    const indexes = [];
    const primaryColumns = [];

    for (const part of splitTopLevelColumns(body)) {
      const trimmed = part.trim();
      const tablePrimary = trimmed.match(/^PRIMARY\s+KEY\s*\(([^)]*)\)/i);
      if (tablePrimary) {
        primaryColumns.push(...parseColumnList(tablePrimary[1]));
        continue;
      }
      const constraintMatch = trimmed.match(/^CONSTRAINT\s+`?([A-Za-z0-9_]+)`?\s+(.*)$/is);
      if (constraintMatch) {
        const definition = constraintMatch[2];
        const constraintPrimary = definition.match(/^PRIMARY\s+KEY\s*\(([^)]*)\)/i);
        if (constraintPrimary) {
          primaryColumns.push(...parseColumnList(constraintPrimary[1]));
          continue;
        }
        const constraintUnique = definition.match(/^UNIQUE(?:\s+(?:KEY|INDEX))?(?:\s+`?([A-Za-z0-9_]+)`?)?\s*\(([^)]*)\)/i);
        if (constraintUnique) {
          indexes.push({
            kind: 'UNIQUE INDEX',
            name: constraintMatch[1],
            columns: parseColumnList(constraintUnique[2]),
          });
        }
        continue;
      }
      const index = parseIndexDefinition(trimmed);
      if (index) {
        indexes.push(index);
        continue;
      }
      const colMatch = trimmed.match(/^`?([A-Za-z0-9_]+)`?\s+([A-Za-z]+)(?:\s*\(([^)]*)\))?/);
      if (!colMatch) {
        continue;
      }
      const commentMatch = trimmed.match(/COMMENT\s+'((?:[^']|'')*)'/i);
      const inlinePrimary = /\bPRIMARY\s+KEY\b/i.test(trimmed);
      if (inlinePrimary) {
        primaryColumns.push(colMatch[1]);
      }
      const notNull = /\bNOT\s+NULL\b/i.test(trimmed);
      const defaultValueMatch = trimmed.match(/\bDEFAULT\s+('(?:[^']|'')*'|-?[A-Za-z0-9_]+(?:\([^)]*\))?)/i);
      columns.push({
        name: colMatch[1],
        type: colMatch[2].toUpperCase(),
        args: colMatch[3] ? colMatch[3].replace(/\s+/g, ' ').trim() : '',
        nullable: !notNull && !inlinePrimary,
        defaultValue: defaultValueMatch ? defaultValueMatch[1] : '',
        comment: commentMatch ? commentMatch[1].replace(/''/g, "'") : '',
      });
    }

    if (primaryColumns.length > 0) {
      indexes.unshift({ kind: 'PRIMARY KEY', name: 'PRIMARY', columns: primaryColumns });
    }
    const table = {
      name: tableName,
      engine: engineMatch ? engineMatch[1] : '',
      charset: charsetMatch ? charsetMatch[1] : '',
      collation: collateMatch ? collateMatch[1] : '',
      comment: tableCommentMatch ? tableCommentMatch[1].replace(/''/g, "'") : '',
      columns,
      indexes,
      primaryColumns,
    };
    tables.push(table);
    tableByName.set(tableName, table);
  }

  const indexRegex = /CREATE\s+(UNIQUE\s+)?INDEX\s+`?([A-Za-z0-9_]+)`?\s+ON\s+`?([A-Za-z0-9_]+)`?\s*\(([^)]*)\)/gi;
  let indexMatch;
  while ((indexMatch = indexRegex.exec(clean)) !== null) {
    const table = tableByName.get(indexMatch[3]);
    if (!table) {
      throw new Error(`Index ${indexMatch[2]} references unknown table ${indexMatch[3]}`);
    }
    table.indexes.push({
      kind: indexMatch[1] ? 'UNIQUE INDEX' : 'INDEX',
      name: indexMatch[2],
      columns: parseColumnList(indexMatch[4]),
    });
  }

  for (const table of tables) {
    const rank = { 'PRIMARY KEY': 0, 'UNIQUE INDEX': 1, INDEX: 2 };
    table.indexes.sort((a, b) => rank[a.kind] - rank[b.kind] || a.name.localeCompare(b.name));
  }
  return tables;
}

function formatColumnType(column) {
  return column.args ? `${column.type}(${column.args})` : column.type;
}

function cell(value) {
  if (!value) {
    return '-';
  }
  return String(value)
    .replace(/\\/g, '\\\\')
    .replace(/\|/g, '\\|')
    .replace(/\r/g, ' ')
    .replace(/\n/g, ' ');
}

function buildMarkdown(tables, source) {
  const lines = [];
  lines.push('# Database Schema');
  lines.push('');
  lines.push('> 生成物：由 `V1__init_schema.sql` 静态解析生成，禁止手工修改。');
  lines.push('> 本文件由 `scripts/generate-db-schema.mjs` 生成，不依赖 H2 或 MySQL。');
  lines.push('');
  lines.push('## 生成信息');
  lines.push('');
  lines.push(`- 数据源：\`${sourceRelative}\``);
  lines.push('- 生成命令：`make generate-db-schema`（等价于 `node scripts/generate-db-schema.mjs`）');
  lines.push(`- 源文件 SHA-256：\`${source.sha256}\``);
  lines.push(`- 业务表数量：${tables.length}`);
  lines.push('- 数据库与版本：MySQL 8.0（InnoDB / utf8mb4 / utf8mb4_0900_ai_ci）');
  lines.push('- 物理外键：0（按 ADR-003 约定不使用物理外键）');
  lines.push('');
  lines.push('## 表概览');
  lines.push('');
  lines.push('| 表名 | 中文表备注 | 字段数 | 索引数 |');
  lines.push('| --- | --- | ---: | ---: |');
  for (const table of tables) {
    lines.push(`| \`${table.name}\` | ${cell(table.comment)} | ${table.columns.length} | ${table.indexes.length} |`);
  }
  lines.push('');
  lines.push('## 表结构');
  lines.push('');
  for (const table of tables) {
    lines.push(`### \`${table.name}\``);
    lines.push('');
    lines.push(`中文表备注：${cell(table.comment)}`);
    lines.push('');
    lines.push('| 字段 | 类型 | 可空 | 默认值 | 中文注释 |');
    lines.push('| --- | --- | --- | --- | --- |');
    for (const column of table.columns) {
      const defaultValue = column.defaultValue ? `\`${cell(column.defaultValue)}\`` : '-';
      lines.push(`| \`${column.name}\` | \`${formatColumnType(column)}\` | ${column.nullable ? '是' : '否'} | ${defaultValue} | ${cell(column.comment)} |`);
    }
    lines.push('');
    lines.push('索引与约束：');
    lines.push('');
    if (table.indexes.length === 0) {
      lines.push('- 无');
    } else {
      for (const index of table.indexes) {
        const cols = index.columns.map((column) => `\`${column}\``).join(', ');
        if (index.kind === 'PRIMARY KEY') {
          lines.push(`- PRIMARY KEY (${cols})`);
        } else {
          lines.push(`- ${index.kind} \`${index.name}\` (${cols})`);
        }
      }
    }
    lines.push('');
    lines.push('物理外键：无');
    lines.push('');
  }
  return `${lines.join('\n').replace(/\n+$/, '')}\n`;
}

const sql = fs.readFileSync(sourcePath, 'utf8');
const tables = parseTables(sql);
if (tables.length === 0) {
  throw new Error('No tables parsed from V1__init_schema.sql');
}
const sha256 = crypto.createHash('sha256').update(sql, 'utf8').digest('hex');
const markdown = buildMarkdown(tables, { sha256 });
fs.mkdirSync(path.dirname(outputPath), { recursive: true });
fs.writeFileSync(outputPath, markdown, 'utf8');
console.log(`Generated docs/generated/db-schema.md with ${tables.length} tables (sha256=${sha256})`);
