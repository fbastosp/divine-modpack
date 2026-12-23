#!/usr/bin/perl
# How our sessions with Claude used the project's rules, skills and documents (the `tidy` skill, D-087).
#
#   perl tools/session-stats.pl            the sessions of the last 14 days
#   perl tools/session-stats.pl 60         of the last 60 days
#
# Reads the logs Claude Code keeps on this PC (~/.claude/projects/<this folder>/*.jsonl) and only counts: which skills
# were used, which folder rules came in, which documents were opened, when code was first edited, how often the
# conversation was summarized. It prints no message and no text of anyone. A "stretch" runs from a session's start, or
# from a summary, to the next summary or the end. Opened isn't followed: the numbers say what was in front of Claude.
# Four logs at a time; under a minute for a month of work. Run it from Git Bash, in the repo.
use strict; use warnings; use POSIX qw(strftime);
my $days = shift // 14;
my $repo = `git rev-parse --show-toplevel`; chomp $repo; die "run it inside the repo\n" unless $repo;
my $win = `cygpath -w "$repo"`; chomp $win; (my $name = $win) =~ s/[^A-Za-z0-9]/-/g;
my $dir = "$ENV{HOME}/.claude/projects/$name";
my @logs = sort { -M $b <=> -M $a } grep { -M $_ <= $days } glob("\"$dir\"/*.jsonl");
die "no session logs of the last $days days in $dir\n" unless @logs;

my @docs = (['workflow', 'docs/workflow.md'], ['vision', 'docs/vision.md'], ['roadmap', 'docs/roadmap.md'], ['backlog', 'docs/backlog.md'],
  ['decisions', 'docs/decisions.md'], ['code principles', 'code-principles.md'], ['modpack principles', 'modpack-principles.md'],
  ['tools list', 'docs/guides/tools.md'], ['test guide', 'test-tools.md'], ['intake guide', 'mod-intake.md'], ['our mods', 'docs/systems/']);
my %ours = map { my ($n) = m{([^/]+)/SKILL\.md$}; $n => 1 } glob("\"$repo\"/.claude/skills/*/SKILL.md");

sub read_log {
  my ($file) = @_;
  my ($id) = $file =~ m{([^/\\]{8})[^/\\]*\.jsonl$};
  my @seg = ({ after => 0 }); my ($first, $context);
  open my $f, '<', $file or return ();
  while (my $l = <$f>) {
    if (!$first && $l =~ /"timestamp":"([^"]{16})/) { $first = $1; $seg[0]{at} = $1 }
    if ($l =~ /"subtype":"compact_boundary"/) { my ($t) = $l =~ /"timestamp":"([^"]{16})/; push @seg, { after => 1, at => $t // '' }; next }
    my $s = $seg[-1];
    if (!defined $context && $l =~ /"usage":\{"input_tokens":(\d+),"cache_creation_input_tokens":(\d+),"cache_read_input_tokens":(\d+)/ && $l !~ /"isSidechain":true/) { $context = $1 + $2 + $3 }
    if ($l =~ /"attachment":\{"type":"nested_memory","path":"[^"]*?rules\\\\([A-Za-z0-9-]+)\.md"/) { $s->{rules}{$1}++; $s->{card} //= ++$s->{n} if $1 eq 'our-mods' }
    if ($l =~ /"type":"user"/) { while ($l =~ m{<command-name>/([a-z-]+)</command-name>}g) { $s->{typed}{$1}++ if $ours{$1} } }
    next unless index($l, '"tool_use"') >= 0;
    while ($l =~ /"type":"tool_use","id":"[^"]*","name":"([^"]+)","input":(\{.{0,1500})/g) {
      my ($tool, $in) = ($1, $2); $s->{n}++; $in =~ s{\\\\}{/}g;
      if ($tool eq 'Skill') { my ($k) = $in =~ /"skill":"([^"]+)"/; $s->{skills}{$k}++ if $k && $ours{$k} }
      elsif ($tool =~ /^(Read|Bash|PowerShell|Grep)$/ && $in !~ /git (add|commit|log|show|diff)/) { for (@docs) { $s->{docs}{$_->[0]}++ if index($in, $_->[1]) >= 0 }
        $s->{card} //= $s->{n} if index($in, 'code-principles.md') >= 0 }
      if ($tool =~ /^(Edit|Write)$/ && $in =~ m{"file_path":"[^"]*mods-src/[^"]*\.(java|json|toml|gradle|properties)"}) { $s->{code} //= $s->{n}; $s->{edits}++ }
    }
  }
  close $f;
  my @out;
  for my $i (0 .. $#seg) {
    my $s = $seg[$i]; my $list = sub { my $h = shift; $h ? join(', ', map { $h->{$_} > 1 ? "$_ x$h->{$_}" : $_ } sort keys %$h) : '-' };
    my $code = !$s->{code} ? '-' : ($s->{card} && $s->{card} <= $s->{code}) ? "rules first ($s->{edits} edits)" : $s->{card} ? "rules after ($s->{edits} edits)" : "no rules ($s->{edits} edits)";
    push @out, join("\t", $s->{at} // '', $id, $s->{after} ? 'summary' : 'start', $s->{n} // 0, $list->($s->{skills}), $list->($s->{typed}), $list->($s->{rules}), $code, $list->($s->{docs}), $i ? '' : ($context // ''));
  }
  return @out;
}

# four logs at a time, each in a process of its own
my @rows; my @queue = @logs;
while (my @batch = splice @queue, 0, 4) {
  my @pipes;
  for my $log (@batch) { my $pid = open(my $p, '-|') // die "fork: $!"; if (!$pid) { print "$_\n" for read_log($log); exit 0 } push @pipes, $p }
  for my $p (@pipes) { while (<$p>) { chomp; push @rows, [split /\t/, $_, -1] } close $p }
}
@rows = sort { $a->[0] cmp $b->[0] } @rows;

printf "%-16s  %-8s  %-7s  %5s  %s\n", 'from', 'session', 'begins', 'steps', 'skills used by Claude | typed by the owner | folder rules | code edits | documents opened';
printf "%-16s  %-8s  %-7s  %5d  %s\n", @$_[0 .. 3], join(' | ', @$_[4 .. 8]) for grep { $_->[3] } @rows;

my @work = grep { $_->[3] } @rows; my (%skill, %typed, %rule, %code); my ($sum, $sess, @ctx) = (0, 0);
for my $r (@work) {
  $r->[2] eq 'summary' ? $sum++ : $sess++; push @ctx, $r->[9] if $r->[9];
  for (split /, /, $r->[4]) { my ($k, $n) = /^(\S+)(?: x(\d+))?$/ or next; $skill{$k} += $n // 1 unless $k eq '-' }
  for (split /, /, $r->[5]) { my ($k, $n) = /^(\S+)(?: x(\d+))?$/ or next; $typed{$k} += $n // 1 unless $k eq '-' }
  $rule{$_}++ for grep { $_ ne '-' } map { s/ x\d+$//r } split /, /, $r->[6];
  if ($r->[7] =~ /^(rules first|rules after|no rules)/) { $code{$1}++ }
}
print "\nIn short, the last $days days (", strftime('%Y-%m-%d', localtime), "):\n";
printf "  %d sessions, summarized %d times\n", $sess, $sum;
printf "  loaded before the first word: %s tokens\n", join(' to ', (sort { $a <=> $b } @ctx)[0, -1]) if @ctx;
printf "  skills used by Claude: %s\n", join(', ', map { "$_ $skill{$_}" } sort { $skill{$b} <=> $skill{$a} } keys %skill) || 'none';
printf "  skills typed by the owner: %s\n", join(', ', map { "$_ $typed{$_}" } sort { $typed{$b} <=> $typed{$a} } keys %typed) || 'none';
my @never = grep { !$skill{$_} && !$typed{$_} } sort keys %ours;
printf "  never used: %s\n", join(', ', @never) || 'none';
printf "  stretches in which a folder's rules came in: %s\n", join(', ', map { "$_ $rule{$_}" } sort keys %rule) || 'none';
printf "  first code edit of a stretch, with the code rules in front: before it %d, only after it %d, never %d\n", $code{'rules first'} // 0, $code{'rules after'} // 0, $code{'no rules'} // 0;
