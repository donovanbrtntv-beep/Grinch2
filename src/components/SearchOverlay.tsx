import { History, Loader2, Play, Search, Trash2, Tv, X } from 'lucide-react';
import { useEffect, useMemo, useRef, useState } from 'react';
import { searchMulti } from '../lib/tmdb';
import type { IptvChannel, MediaType, TmdbMedia } from '../types';
import { MediaCard } from './MediaCard';

const SEARCH_HISTORY_KEY = 'grinchtv_search_history';
const MAX_SEARCH_HISTORY = 12;

function loadSearchHistory(): string[] {
  try {
    const raw = localStorage.getItem(SEARCH_HISTORY_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed)
      ? parsed.filter((x): x is string => typeof x === 'string' && x.trim().length >= 2).slice(0, MAX_SEARCH_HISTORY)
      : [];
  } catch {
    return [];
  }
}

function persistSearchHistory(items: string[]) {
  try {
    localStorage.setItem(SEARCH_HISTORY_KEY, JSON.stringify(items.slice(0, MAX_SEARCH_HISTORY)));
  } catch {
    // ignore storage errors
  }
}

interface SearchOverlayProps {
  open: boolean;
  onClose: () => void;
  onSelectMedia: (type: MediaType, id: number) => void;
  onQuickPlayMedia: (item: TmdbMedia, type: MediaType) => void;
  channels: IptvChannel[];
  onPlayChannel: (channel: IptvChannel) => void;
}

export function SearchOverlay({
  open,
  onClose,
  onSelectMedia,
  onQuickPlayMedia,
  channels,
  onPlayChannel,
}: SearchOverlayProps) {
  const [query, setQuery] = useState('');
  const [results, setResults] = useState<TmdbMedia[]>([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [history, setHistory] = useState<string[]>(() => loadSearchHistory());
  const inputRef = useRef<HTMLInputElement>(null);

  const addHistory = (raw: string) => {
    const clean = raw.trim();
    if (clean.length < 2) return;
    setHistory((prev) => {
      const next = [clean, ...prev.filter((item) => item.toLowerCase() !== clean.toLowerCase())].slice(
        0,
        MAX_SEARCH_HISTORY
      );
      persistSearchHistory(next);
      return next;
    });
  };

  const removeHistoryItem = (term: string) => {
    setHistory((prev) => {
      const next = prev.filter((item) => item.toLowerCase() !== term.toLowerCase());
      persistSearchHistory(next);
      return next;
    });
  };

  const clearHistory = () => {
    setHistory([]);
    persistSearchHistory([]);
  };

  useEffect(() => {
    if (!open) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
    };
    document.addEventListener('keydown', onKey);
    const timer = setTimeout(() => {
      const input = inputRef.current;
      if (input) {
        input.focus({ preventScroll: true });
        // On Android WebView / TV, blur immediately so software keyboard doesn't pop up automatically on load
        input.blur();
      }
    }, 60);
    return () => {
      document.removeEventListener('keydown', onKey);
      clearTimeout(timer);
    };
  }, [open, onClose]);

  useEffect(() => {
    if (!open) return;
    const trimmed = query.trim();
    if (trimmed.length < 2) {
      setResults([]);
      setError(null);
      setLoading(false);
      return;
    }

    let cancelled = false;
    setLoading(true);
    setError(null);

    const timer = setTimeout(async () => {
      try {
        const data = await searchMulti(trimmed);
        if (!cancelled) setResults(data);
      } catch (err) {
        if (!cancelled) {
          setError(err instanceof Error ? err.message : 'Erreur lors de la recherche.');
        }
      } finally {
        if (!cancelled) setLoading(false);
      }
    }, 280);

    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [query, open]);

  const matchedChannels = useMemo(() => {
    const trimmed = query.trim().toLowerCase();
    if (trimmed.length < 2) return [];
    return channels
      .filter(
        (ch) =>
          ch.name.toLowerCase().includes(trimmed) ||
          ch.group.toLowerCase().includes(trimmed)
      )
      .slice(0, 6);
  }, [channels, query]);

  const resetSearch = () => {
    setQuery('');
    setResults([]);
    setError(null);
  };

  if (!open) return null;

  return (
    <div
      className="fixed inset-0 z-50 bg-[#050705]/95 backdrop-blur-md flex flex-col"
      role="dialog"
      aria-modal="true"
      aria-label="Recherche GrinchTV"
    >
      <div className="mx-auto w-full max-w-[1200px] px-4 sm:px-6 lg:px-10 py-6 flex flex-col h-full gap-6">
        <div className="flex items-center gap-3 border-b border-[#1f271f] pb-4">
          <Search className="h-5 w-5 text-[#65c429] shrink-0" />
          <input
            ref={inputRef}
            type="search"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            onKeyDown={(e) => {
              if (e.key === 'Enter' || e.key === 'Select' || e.keyCode === 13 || e.keyCode === 23) {
                // User pressed OK/Enter on the search input: explicitly request keyboard focus and save query
                if (query.trim().length >= 2) {
                  addHistory(query);
                } else {
                  e.currentTarget.focus();
                }
              }
            }}
            placeholder="Rechercher un film, une série ou une chaîne TV..."
            className="flex-1 bg-transparent text-lg sm:text-xl text-[#f3f5f1] placeholder:text-[#707a6f] focus:outline-none"
          />
          {query && (
            <button
              type="button"
              onClick={resetSearch}
              aria-label="Effacer la saisie"
              className="h-9 px-2.5 rounded-lg border border-[#1f271f] text-xs font-medium text-[#9aa39a] hover:bg-[#151b15] hover:text-[#f3f5f1] flex items-center gap-1 shrink-0 transition-colors"
            >
              <X className="h-3.5 w-3.5" />
            </button>
          )}
          {loading && <Loader2 className="h-5 w-5 text-[#65c429] animate-spin shrink-0" />}
          <button
            type="button"
            onClick={onClose}
            aria-label="Fermer la recherche"
            className="h-10 w-10 rounded-lg border border-[#1f271f] text-[#d7dfd6] hover:bg-[#151b15] hover:text-[#f3f5f1] flex items-center justify-center shrink-0 transition-colors"
          >
            <X className="h-5 w-5" />
          </button>
        </div>

        <div className="flex-1 overflow-y-auto space-y-8 pb-8">
          {query.trim().length < 2 && history.length > 0 && (
            <section className="space-y-3">
              <div className="flex items-center justify-between gap-3">
                <div className="flex items-center gap-2 text-sm font-semibold text-[#d7dfd6]">
                  <History className="h-4 w-4 text-[#65c429]" />
                  <span>Recherches récentes</span>
                </div>
                <button
                  type="button"
                  onClick={clearHistory}
                  className="inline-flex items-center gap-1.5 rounded-lg border border-[#d9383a]/40 bg-[#d9383a]/10 px-3 py-1.5 text-xs font-semibold text-[#f27c7e] hover:bg-[#d9383a]/20 transition-colors"
                >
                  <Trash2 className="h-3.5 w-3.5" />
                  <span>Effacer</span>
                </button>
              </div>
              <div className="flex flex-wrap gap-2">
                {history.map((term) => (
                  <div
                    key={term}
                    className="inline-flex items-center gap-1 rounded-lg border border-[#242e24] bg-[#101510] pl-3 pr-1.5 py-1.5 text-sm text-[#e4eae3] hover:border-[#65c429]/50 transition-colors"
                  >
                    <button
                      type="button"
                      onClick={() => {
                        setQuery(term);
                        addHistory(term);
                      }}
                      className="inline-flex items-center gap-1.5 text-left"
                    >
                      <History className="h-3.5 w-3.5 text-[#707a6f] shrink-0" />
                      <span className="max-w-[220px] truncate">{term}</span>
                    </button>
                    <button
                      type="button"
                      onClick={() => removeHistoryItem(term)}
                      aria-label={`Supprimer ${term}`}
                      className="rounded p-0.5 text-[#707a6f] hover:text-[#f3f5f1] hover:bg-[#1f271f] transition-colors"
                    >
                      <X className="h-3.5 w-3.5" />
                    </button>
                  </div>
                ))}
              </div>
            </section>
          )}

          {query.trim().length < 2 && history.length === 0 && (
            <div className="py-16 text-center text-[#9aa39a] space-y-2">
              <p className="text-base font-medium text-[#d7dfd6]">
                Explorez tout le catalogue TMDB et vos chaînes en direct
              </p>
              <p className="text-sm">
                Tapez au moins 2 caractères pour afficher les résultats instantanés.
              </p>
            </div>
          )}

          {error && (
            <div className="rounded-lg border border-[#d9383a]/40 bg-[#d9383a]/10 px-4 py-3 text-sm text-[#f7baba]">
              {error}
            </div>
          )}

          {matchedChannels.length > 0 && (
            <section className="space-y-3">
              <h3 className="text-sm font-semibold text-[#9aa39a]">
                Chaînes TV en direct ({matchedChannels.length})
              </h3>
              <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-3">
                {matchedChannels.map((ch) => (
                  <button
                    key={ch.id}
                    type="button"
                    onClick={() => {
                      addHistory(query);
                      resetSearch();
                      onPlayChannel(ch);
                      onClose();
                    }}
                    className="flex items-center gap-3 p-3 rounded-lg bg-[#0f130f] border border-[#1f271f] hover:border-[#65c429]/50 text-left transition-colors"
                  >
                    <div className="h-11 w-14 rounded bg-[#161c16] flex items-center justify-center overflow-hidden shrink-0">
                      {ch.logo ? (
                        <img
                          src={ch.logo}
                          alt={ch.name}
                          referrerPolicy="no-referrer"
                          className="h-full w-full object-contain p-1"
                        />
                      ) : (
                        <Tv className="h-5 w-5 text-[#65c429]/70" />
                      )}
                    </div>
                    <div className="min-w-0 flex-1">
                      <p className="text-sm font-semibold text-[#f3f5f1] truncate">{ch.name}</p>
                      <p className="text-xs text-[#9aa39a] truncate">{ch.group}</p>
                    </div>
                    <Play className="h-4 w-4 text-[#65c429] shrink-0" />
                  </button>
                ))}
              </div>
            </section>
          )}

          {results.length > 0 && (
            <section className="space-y-3">
              <h3 className="text-sm font-semibold text-[#9aa39a] tabular-nums">
                Films et séries ({results.length})
              </h3>
              <div className="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 lg:grid-cols-5 gap-4 sm:gap-5">
                {results.map((item) => (
                  <MediaCard
                    key={`${item.media_type}-${item.id}`}
                    item={item}
                    onSelect={(type, id) => {
                      addHistory(query);
                      resetSearch();
                      onClose();
                      onSelectMedia(type, id);
                    }}
                    onQuickPlay={(m, type) => {
                      addHistory(query);
                      resetSearch();
                      onClose();
                      onQuickPlayMedia(m, type);
                    }}
                  />
                ))}
              </div>
            </section>
          )}

          {!loading && !error && query.trim().length >= 2 && results.length === 0 && matchedChannels.length === 0 && (
            <p className="py-12 text-center text-sm text-[#9aa39a]">
              Aucun résultat pour « {query.trim()} ».
            </p>
          )}
        </div>
      </div>
    </div>
  );
}
