"""Behavioral regression gates for the consolidated MSA performance changes."""
import copy
import hashlib
import json
import random


def test_overlap_preserves_longest_suffix_prefix():
    from agent.conversation_loop import _continuation_overlap_length

    rng = random.Random(2718)
    for _ in range(150):
        previous = ''.join(rng.choices('abc🙂', k=rng.randrange(20, 180)))
        continuation = previous[-rng.randrange(1, 180):] + 'xyz' * 90
        expected = max((n for n in range(32, min(len(previous), len(continuation)) + 1)
                        if previous[-n:] == continuation[:n]), default=0)
        assert _continuation_overlap_length(previous, continuation) == expected


def test_usage_anchor_digest_preserves_entire_prefix_and_detects_edits():
    from agent.usage_anchor import _priced_prefix_fingerprint, message_fingerprint

    messages = [{'role': 'user', 'content': f'row {i} 🙂'} for i in range(520)]
    for count in (1, 255, 256, 257, 512, 520):
        rows = [(m['role'], message_fingerprint(m)) for m in messages[:count]]
        expected = hashlib.sha256(json.dumps(rows, separators=(',', ':'),
                                             ensure_ascii=True).encode('utf-8')).hexdigest()
        assert _priced_prefix_fingerprint(messages, count) == expected
    original = _priced_prefix_fingerprint(messages, len(messages))
    messages[0]['content'] = 'edited'
    assert _priced_prefix_fingerprint(messages, len(messages)) != original
    assert _priced_prefix_fingerprint(messages, len(messages) + 1) is None


def test_prompt_cache_selects_latest_eligible_messages_without_mutation(monkeypatch):
    import agent.prompt_caching as pc

    messages = [{'role': 'user', 'content': f'row {i}'} for i in range(100)]
    before = copy.deepcopy(messages)
    actual = pc._can_carry_marker
    calls = []

    def counted(*args, **kwargs):
        calls.append(1)
        return actual(*args, **kwargs)

    monkeypatch.setattr(pc, '_can_carry_marker', counted)
    planned = pc.apply_anthropic_cache_control(messages)
    assert messages == before
    assert len(calls) == 4
    assert [i for i, m in enumerate(planned) if pc._has_part_marker(m.get('content'))] == [96, 97, 98, 99]


def test_skill_category_snapshot_preserves_precedence(monkeypatch, tmp_path):
    import tools.skills_tool as st

    local = tmp_path / 'local'
    external = local / 'external'
    skill = external / 'coding' / 'example' / 'SKILL.md'

    def unexpected():
        raise AssertionError('snapshot lookup must not reread configuration')

    monkeypatch.setattr(st, '_skills_dir', unexpected)
    assert st._get_category_from_path(skill, dirs_to_check=[local, external]) == 'external'
    assert st._get_category_from_path(skill, dirs_to_check=[external]) == 'coding'
    assert st._get_category_from_path(skill, dirs_to_check=[]) is None


def test_prompt_records_yield_before_reading_later_messages():
    from hermes_cli.session_export import iter_user_prompt_records

    class Messages(list):
        def __iter__(self):
            yield {'role': 'user', 'content': 'first'}
            raise AssertionError('later messages read too early')

    records = iter_user_prompt_records([{'id': 'example', 'messages': Messages([None])}])
    assert next(records)['text'] == 'first'
    records.close()
