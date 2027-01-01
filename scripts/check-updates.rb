#!/usr/bin/env ruby
# Opens GitHub issues when Minecraft or a mod we support updates (run daily by .github/workflows/updates.yml):
#   - one per Minecraft release we don't support yet, showing which loaders and key mods are ready for it
#   - one per key mod, updated in place while newer versions keep coming
#   - one list of every other mod the tests use, on Mondays
# What we test with is read from the Gradle files, so there's no second list to keep. Closing an issue means "dealt with":
# the versions it showed are never raised again. Updating the version in the Gradle files closes it too.
# Needs Ruby and gh. --dry-run prints the issues instead of writing them; --weekly includes the Monday list today.
require 'json'
require 'net/http'
require 'open3'
require 'time'

# The mods with compatibility code or tests of their own, by Modrinth slug. Each gets its own issue.
KEY_MODS = {
  'fresh-animations' => 'Fresh Animations',
  'entity-model-features' => 'Entity Model Features',
  'entitytexturefeatures' => 'Entity Texture Features',
  'icys-better-horses' => "Icy's Better Horses",
  'dragns-livestock-overhaul' => "DragN's Livestock Overhaul",
  'realistic-horse-genetics' => 'Realistic Horse Genetics',
  'spatial-gui' => 'Spatial GUI',
  'leawind-third-person' => "Leawind's Third Person",
  'shoulder-surfing-reloaded' => 'Shoulder Surfing Reloaded',
  'real-camera' => 'Real Camera',
  'epic-fight' => 'Epic Fight',
  'musket-mod' => "ewewukek's Musket Mod",
}.freeze
# Mods players report problems with that no test uses, for the Monday list: a CurseForge name and the day we last looked.
CURSEFORGE_MODS = { 'minecolonies' => '2027-01-01' }.freeze

LABEL = 'updates'
DRY = ARGV.include?('--dry-run')
WEEKLY = ARGV.include?('--weekly') || Time.now.utc.monday?
$problems = []
$versions = {}

class NotFound < StandardError; end

def get(url, tries: 4)
  uri = URI(url)
  tries.times do |try|
    sleep(5 * try)
    begin
      res = Net::HTTP.start(uri.host, uri.port, use_ssl: true, open_timeout: 15, read_timeout: 30) do |http|
        http.get(uri.request_uri, 'User-Agent' => 'mod-update-check')
      end
    rescue SystemCallError, SocketError, Timeout::Error, OpenSSL::SSL::SSLError, EOFError
      next
    end
    return JSON.parse(res.body) if res.code == '200'
    raise NotFound, url if res.code == '404'
  end
  raise "no answer from #{url}"
end

def gh(path, method: 'GET', body: nil, paginate: false)
  args = ['gh', 'api', "repos/#{$repo}/#{path}", '-X', method]
  args += ['--paginate', '--slurp'] if paginate
  args += ['--input', '-'] if body
  out, err, status = Open3.capture3(*args, stdin_data: body ? body.to_json : '')
  raise "gh #{method} #{path}: #{err}" unless status.success?
  data = JSON.parse(out.force_encoding('utf-8'))
  paginate ? data.flatten(1) : data
end

# Names come from other people's uploads: keep only what a version number needs, so none can format or mention anything.
def clean(text) = text.to_s.gsub(/[^\w.+\- ]/, '')[0, 60]

def day(time) = time[0, 10]

Pin = Struct.new(:slug, :version, :where)

# Every Modrinth version the Gradle files name: "slug:id" (or a property holding the version), and download links.
def pins
  gradle = Dir['*.gradle', 'gradle/*.gradle'].to_h { |f| [File.basename(f), File.read(f, encoding: 'utf-8')] }
  properties = Dir['versions/*/gradle.properties'].to_h { |f| [File.basename(File.dirname(f)), File.read(f, encoding: 'utf-8')] }
  by_property = gradle.values.flat_map { |t| t.scan(/maven\.modrinth:([a-z0-9-]+):\$\{project\.(\w+)\}/) }.to_h { |slug, name| [name, slug] }
  found = []
  gradle.each { |f, t| t.scan(/[".:]([a-z0-9][a-z0-9-]+):([A-Za-z0-9]{8})"/) { |slug, id| found << Pin.new(slug, id, f) } }
  properties.each do |node, text|
    text.scan(/^(\w+)=(.*)$/) do |name, value|
      value = value.strip
      found << Pin.new(by_property[name], value, node) if by_property[name]
      value.scan(/([a-z0-9][a-z0-9-]+):([A-Za-z0-9]{8})(?=,|$)/) { |slug, id| found << Pin.new(slug, id, node) } if name.end_with?('_mods')
      value.scan(%r{cdn\.modrinth\.com/data/\w+/versions/(\w{8})/}) { |(id)| found << Pin.new('fresh-animations', id, node) } if name == 'fresh_animations_url'
    end
  end
  found.uniq
end

def versions(slug)
  $versions[slug] ||= get("https://api.modrinth.com/v2/project/#{slug}/version?include_changelog=false")
end

def loader(node) = node[/-(neoforge|forge)\z/, 1] || 'fabric'

# The version a pin means. A version number can be shared by several loaders' files, so the build decides which.
def resolve(pin)
  all = versions(pin.slug)
  all.find { |v| v['id'] == pin.version } || begin
    same = all.select { |v| v['version_number'] == pin.version }
    same.find { |v| v['loaders'].include?(loader(pin.where)) } || same.first
  end || raise("#{pin.slug} #{pin.version} (#{pin.where}) isn't on Modrinth any more")
end

# The newest version a pin could move to: same Minecraft and loader, and no beta unless the pin is one.
def newer(current, all)
  all.select do |v|
    v['date_published'] > current['date_published'] && (v['loaders'] & current['loaders']).any? &&
      (v['game_versions'] & current['game_versions']).any? && (v['version_type'] == 'release' || current['version_type'] != 'release')
  end.max_by { |v| v['date_published'] }
end

Update = Struct.new(:id, :name, :url, :date, :from, :where)

# The updates for one mod, or nil when it couldn't be checked (so its issue is left as it is).
def updates(slug, mod_pins)
  rows = mod_pins.filter_map do |pin|
    current = resolve(pin)
    latest = newer(current, versions(slug))
    [latest, clean(current['version_number']), pin.where.delete_suffix('.gradle')] if latest
  end
  rows.group_by { |latest, _, _| latest['id'] }.map do |id, group|
    latest = group[0][0]
    Update.new(id, clean(latest['version_number']), "https://modrinth.com/project/#{slug}/version/#{id}", latest['date_published'],
      group.map { |r| r[1] }.uniq, group.map { |r| r[2] }.uniq)
  end.sort_by(&:date).reverse
rescue StandardError => e
  $problems << "#{slug}: #{e.message}"
  nil
end

def curseforge(slug, since)
  file = get("https://api.cfwidget.com/minecraft/mc-mods/#{slug}")['files'].select { |f| f['type'] == 'release' }.max_by { |f| f['uploaded_at'] }
  return [] unless file && file['uploaded_at'] > since
  [Update.new("cf#{file['id'].to_i}", clean(file['display']), "https://www.curseforge.com/minecraft/mc-mods/#{slug}/files/#{file['id'].to_i}",
    file['uploaded_at'], ["seen #{since}"], ['not in any test'])]
rescue StandardError => e
  $problems << "#{slug} (CurseForge): #{e.message}"
  nil
end

# --- Issues. A hidden first line says what an issue is for and what it has shown.

def marker(issue) = JSON.parse(issue['body'].to_s[/\A<!-- update-check (\{.*?\}) -->/, 1] || '{}')

def ours(key) = $issues.select { |i| i['labels'].any? { |l| l['name'] == LABEL } && marker(i)['key'] == key }

# What closed issues for this key have shown: dealt with.
def dealt_with(key) = ours(key).select { |i| i['state'] == 'closed' }.flat_map { |i| marker(i)['shown'] || [] }

# Opens the issue for a key, or brings the open one up to date. `shown` maps what it shows to how a comment names it: an
# edit notifies nobody, so anything new also gets a comment.
def publish(key, title, text, shown)
  body = "<!-- update-check #{{ key: key, shown: shown.keys }.to_json} -->\n#{text}"
  issue = ours(key).find { |i| i['state'] == 'open' }
  unless issue
    puts "OPEN #{title}\n#{text}\n\n"
    gh('issues', method: 'POST', body: { title: title, body: body, labels: [LABEL], assignees: [$repo.split('/')[0]] }) unless DRY
    return
  end
  return puts("SAME ##{issue['number']} #{title}") if issue['body'].gsub("\r\n", "\n").strip == body.strip
  fresh = shown.except(*marker(issue)['shown']).values
  puts "EDIT ##{issue['number']} #{title}#{" (new: #{fresh.join(', ')})" if fresh.any?}"
  return if DRY
  gh("issues/#{issue['number']}", method: 'PATCH', body: { body: body })
  gh("issues/#{issue['number']}/comments", method: 'POST', body: { body: "New: #{fresh.join(', ')}" }) if fresh.any?
end

def finish(key)
  ours(key).select { |i| i['state'] == 'open' }.each do |issue|
    puts "CLOSE ##{issue['number']} #{issue['title']}"
    next if DRY
    gh("issues/#{issue['number']}/comments", method: 'POST', body: { body: 'The tests now use the newest versions.' })
    gh("issues/#{issue['number']}", method: 'PATCH', body: { state: 'closed' })
  end
end

CLOSING = "Nothing to do? Close this, and it stays quiet until something newer comes out.".freeze

def table(list)
  ['| New version | Out | Tested with | Used in |', '| --- | --- | --- | --- |',
   *list.map { |u| "| [#{u.name}](#{u.url}) | #{day(u.date)} | #{u.from.join(', ')} | #{u.where.join(', ')} |" }].join("\n")
end

def check_mod(slug, name, mod_pins)
  key = "mod:#{slug}"
  list = updates(slug, mod_pins) or return
  return finish(key) if list.empty?
  list.reject! { |u| dealt_with(key).include?(u.id) }
  return if list.empty?
  publish(key, "#{name} has updated", "#{table(list)}\n\nMove the versions in the Gradle files, run the mod's tests (`docs/testing.md`) and fix what broke. #{CLOSING}",
    list.to_h { |u| [u.id, "[#{u.name}](#{u.url})"] })
end

def check_rest(by_slug)
  key = 'mods'
  lists = by_slug.map { |slug, mod_pins| [slug, updates(slug, mod_pins)] } + CURSEFORGE_MODS.map { |slug, since| [slug, curseforge(slug, since)] }
  known = lists.to_h.compact.reject { |_, l| l.empty? }
  return (finish(key) if lists.all? { |_, l| l }) if known.empty?
  done = dealt_with(key)
  known = known.transform_values { |l| l.reject { |u| done.include?(u.id) } }.reject { |_, l| l.empty? }
  return if known.empty?
  text = ['| Mod | New version | Out | Tested with |', '| --- | --- | --- | --- |',
    *known.sort.flat_map { |slug, l| l.map { |u| "| #{slug} | [#{u.name}](#{u.url}) | #{day(u.date)} | #{u.from.join(', ')} |" } }].join("\n")
  publish(key, 'Other mods we test with have updated', "#{text}\n\nUpdated on Mondays. #{CLOSING}",
    known.flat_map { |slug, l| l.map { |u| [u.id, "#{slug} [#{u.name}](#{u.url})"] } }.to_h)
end

# --- Minecraft

def check_minecraft
  supported = Dir['versions/*/gradle.properties'].flat_map do |f|
    File.read(f, encoding: 'utf-8').scan(/^(?:minecraft_version|game_versions)=(.*)$/).flat_map { |(v)| v.split(',').map(&:strip) }
  end.uniq
  releases = get('https://piston-meta.mojang.com/mc/game/version_manifest_v2.json')['versions'].select { |v| v['type'] == 'release' }
  newest = releases.select { |v| supported.include?(v['id']) }.map { |v| v['releaseTime'] }.max
  # (A release someone already opened an issue for, by the same title, is left to them.)
  asked = $issues.map { |i| i['title'] }.grep(/\ASupport Minecraft /).flat_map { |t| t.scan(/\d+(?:\.\d+)+/) }
  releases.select { |v| v['releaseTime'] > newest }.reverse_each do |release|
    version = clean(release['id'])
    key = "minecraft:#{version}"
    next if ours(key).empty? ? asked.include?(version) : ours(key).none? { |i| i['state'] == 'open' }
    ready = loaders(version)
    # (A resource pack's loader is "minecraft".)
    mods = KEY_MODS.map do |slug, name|
      builds = versions(slug).select { |v| v['game_versions'].include?(version) }
      "| [#{name}](https://modrinth.com/project/#{slug}) | #{builds.empty? ? 'not yet' : builds.flat_map { |b| b['loaders'] }.uniq.sort.join(', ').sub('minecraft', 'yes')} |"
    end
    text = ["Minecraft #{version} came out on #{day(release['releaseTime'])}.", '', '| | Ready |', '| --- | --- |',
      *ready.map { |name, v| "| #{name} | #{v || 'not yet'} |" }, *mods, '',
      'Checked daily while this is open. First see whether the newest jar already runs on it (`docs/porting.md`).'].join("\n")
    publish(key, "Support Minecraft #{version}", text, ready.compact.to_h { |name, v| [name, "#{name} #{v}"] })
  end
rescue StandardError => e
  $problems << "Minecraft: #{e.message}"
end

# What each loader offers for a Minecraft version, or nil.
def loaders(version)
  fabric = get('https://meta.fabricmc.net/v2/versions/game').any? { |v| v['version'] == version }
  api = versions('fabric-api').select { |v| v['game_versions'].include?(version) }.max_by { |v| v['date_published'] }
  # (NeoForge counts from Minecraft's own number, always three parts long: 26.4 is 26.4.0.x.)
  prefix = "#{version.count('.') == 1 ? "#{version}.0" : version}."
  neoforge = get('https://maven.neoforged.net/api/maven/versions/releases/net/neoforged/neoforge')['versions'].select { |v| v.start_with?(prefix) }.last
  forge = get('https://files.minecraftforge.net/net/minecraftforge/forge/promotions_slim.json')['promos']["#{version}-latest"]
  { 'Fabric Loader' => ('yes' if fabric), 'Fabric API' => api && clean(api['version_number']), 'NeoForge' => neoforge && clean(neoforge), 'Forge' => forge && clean(forge) }
end

Dir.chdir(File.join(__dir__, '..'))
$stdout.sync = true
$repo = ENV['GITHUB_REPOSITORY'] || `gh repo view --json nameWithOwner --jq .nameWithOwner`.strip
$issues = gh('issues?state=all&per_page=100', paginate: true).reject { |i| i['pull_request'] }
unless DRY || gh('labels?per_page=100', paginate: true).any? { |l| l['name'] == LABEL }
  gh('labels', method: 'POST', body: { name: LABEL, color: 'fbca04', description: 'Minecraft or a mod we support has a new version' })
end

by_slug = pins.group_by(&:slug)
abort 'No mod versions found in the Gradle files: has their format changed?' if by_slug.size < 20
(KEY_MODS.keys - by_slug.keys).each { |slug| $problems << "#{slug}: a key mod, but the Gradle files name no version of it" }
# Fetched a few at a time, as one at a time takes minutes. (One that fails is tried again when its turn comes.)
queue = Queue.new([*KEY_MODS.keys, 'fabric-api', *(by_slug.keys if WEEKLY)].uniq).close
Array.new(4) { Thread.new { while (slug = queue.pop) do versions(slug) rescue nil end } }.each(&:join)

check_minecraft
KEY_MODS.each { |slug, name| check_mod(slug, name, by_slug[slug]) if by_slug[slug] }
check_rest(by_slug.except(*KEY_MODS.keys)) if WEEKLY
puts "Checked #{by_slug.size} mods and Minecraft."

# (A failed run emails the repository's owner.)
unless $problems.empty?
  $problems.each { |p| puts "::error::#{p}" }
  exit 1
end
