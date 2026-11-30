import { useState, useRef, useEffect } from "react";
import { useNavigate } from "react-router-dom";
import ThemeToggle from "../ui/ThemeToggle";
import { Search, Library, UserCircle, LogOut, Clock, LayoutDashboard, Compass, ShieldAlert } from "lucide-react";
import { Button } from "../ui/button";
import { useAuth } from "../../contexts/AuthContext";
import { searchBooks, type BookDto } from "../../lib/books";
import SearchSuggestionsDropdown from "../books/SearchSuggestionsDropdown";
import {
    getRecentSearches,
    saveRecentSearch,
    removeRecentSearch,
    clearRecentSearches,
} from "../../lib/search-history";

export default function NavBar() {
    const navigate = useNavigate();
    const { role, user, logout } = useAuth();
    const userId = user?.id;

    const [searchValue, setSearchValue] = useState('');
    const [suggestions, setSuggestions] = useState<BookDto[]>([]);
    const [suggestionsLoading, setSuggestionsLoading] = useState(false);
    const [isSuggestionsOpen, setIsSuggestionsOpen] = useState(false);
    const [recentSearches, setRecentSearches] = useState<string[]>(() => getRecentSearches(userId));

    const searchRef = useRef<HTMLDivElement>(null);
    const reqIdRef = useRef(0);

    // Refresh user-scoped search history when auth state changes
    useEffect(() => {
        const timer = setTimeout(() => {
            setRecentSearches(getRecentSearches(userId));
        }, 0);
        return () => clearTimeout(timer);
    }, [userId, role]);

    // Live search suggestions debounce
    useEffect(() => {
        const query = searchValue.trim();
        const curId = ++reqIdRef.current;

        const timer = setTimeout(async () => {
            if (!query) {
                setSuggestions([]);
                setSuggestionsLoading(false);
                return;
            }

            setSuggestionsLoading(true);
            try {
                const res = await searchBooks({ q: query, size: 8 });
                if (curId === reqIdRef.current) {
                    setSuggestions(res.content);
                }
            } catch (err) {
                if (curId === reqIdRef.current) {
                    console.error("Failed to fetch suggestions:", err);
                    setSuggestions([]);
                }
            } finally {
                if (curId === reqIdRef.current) {
                    setSuggestionsLoading(false);
                }
            }
        }, query ? 250 : 0);

        return () => clearTimeout(timer);
    }, [searchValue]);

    // Close on outside click or Escape key
    useEffect(() => {
        const handleClickOutside = (e: MouseEvent) => {
            if (searchRef.current && !searchRef.current.contains(e.target as Node)) {
                setIsSuggestionsOpen(false);
            }
        };

        const handleKeyDown = (e: KeyboardEvent) => {
            if (e.key === 'Escape') {
                setIsSuggestionsOpen(false);
            }
        };

        document.addEventListener('mousedown', handleClickOutside);
        document.addEventListener('keydown', handleKeyDown);
        return () => {
            document.removeEventListener('mousedown', handleClickOutside);
            document.removeEventListener('keydown', handleKeyDown);
        };
    }, []);

    const handleSearch = (e?: React.FormEvent, customQuery?: string) => {
        if (e) e.preventDefault();
        setIsSuggestionsOpen(false);
        const targetQuery = customQuery !== undefined ? customQuery : searchValue;
        const trimmed = targetQuery.trim();
        if (customQuery !== undefined) {
            setSearchValue(customQuery);
        }
        if (trimmed) {
            const updated = saveRecentSearch(trimmed, userId);
            setRecentSearches(updated);
            navigate(`/search?q=${encodeURIComponent(trimmed)}`);
        } else {
            navigate('/search');
        }
    };

    const handleSelectRecentSearch = (term: string) => {
        handleSearch(undefined, term);
    };

    const handleRemoveRecentSearch = (term: string) => {
        const updated = removeRecentSearch(term, userId);
        setRecentSearches(updated);
    };

    const handleClearRecentSearches = () => {
        clearRecentSearches(userId);
        setRecentSearches([]);
    };

    const handleHomeClick = () => {
        if (role === 'user' || role === 'admin') {
            navigate('/dashboard');
        } else {
            navigate('/');
        }
    };

    return (
        <header className="sticky top-0 z-50 w-full border-b border-gray-100 bg-white/80 backdrop-blur-md">
            <div className="container mx-auto px-4 h-16 flex items-center justify-between gap-4">
                {/* Logo, Brand */}
                <div className="flex items-center gap-2 cursor-pointer shrink-0" onClick={handleHomeClick}>
                    <div className="bg-[#e60023] p-1.5 rounded-lg">
                        <Library className="w-5 h-5 text-white" />
                    </div>
                    <span className="font-bold text-xl tracking-tight hidden sm:block">
                        Thư viện điện tử
                    </span>
                </div>

                {/* Search Bar with Suggestions */}
                <div ref={searchRef} className="relative flex-1 max-w-2xl mx-auto">
                    <form onSubmit={handleSearch}>
                        <div className="relative group">
                            <div className="absolute inset-y-0 left-0 pl-3 flex items-center pointer-events-none">
                                <Search className="h-4 w-4 text-gray-400 group-focus-within:text-[#e60023]" />
                            </div>
                            <input
                                type="text"
                                value={searchValue}
                                onChange={e => {
                                    setSearchValue(e.target.value);
                                    setIsSuggestionsOpen(true);
                                }}
                                onFocus={() => {
                                    setRecentSearches(getRecentSearches(userId));
                                    setIsSuggestionsOpen(true);
                                }}
                                className="block w-full pl-10 pr-4 py-2 border border-gray-200 rounded-full bg-gray-50 focus:bg-white focus:outline-none focus:ring-2 focus:ring-[#e60023]/20 focus:border-[#e60023] transition-all text-sm"
                                placeholder="Tìm theo tên sách hoặc tác giả..."
                                aria-label="Tìm kiếm sách"
                            />
                        </div>
                    </form>
                    <SearchSuggestionsDropdown
                        isOpen={isSuggestionsOpen}
                        loading={suggestionsLoading}
                        suggestions={suggestions}
                        query={searchValue}
                        onSelectBook={(bookId) => {
                            setIsSuggestionsOpen(false);
                            navigate(`/books/${bookId}`);
                        }}
                        recentSearches={recentSearches}
                        onSelectRecentSearch={handleSelectRecentSearch}
                        onRemoveRecentSearch={handleRemoveRecentSearch}
                        onClearRecentSearches={handleClearRecentSearches}
                    />
                </div>

                {/* Actions */}
                <div className="flex items-center gap-2 shrink-0">
                    <ThemeToggle />
                    {role === 'user' || role === 'admin' ? (
                        <div className="flex items-center gap-1 md:gap-2">
                            <Button variant="ghost" size="sm" onClick={() => navigate("/dashboard")} className="flex items-center gap-1.5 text-gray-700">
                                <LayoutDashboard className="w-4 h-4" />
                                <span className="hidden md:inline">Tổng quan</span>
                            </Button>
                            <Button variant="ghost" size="sm" onClick={() => navigate("/explore")} className="flex items-center gap-1.5 text-gray-700">
                                <Compass className="w-4 h-4" />
                                <span className="hidden md:inline">Khám phá</span>
                            </Button>
                            <Button variant="ghost" size="sm" onClick={() => navigate("/history")} className="flex items-center gap-1.5 text-gray-700">
                                <Clock className="w-4 h-4" />
                                <span className="hidden md:inline">Lịch sử</span>
                            </Button>
                            <Button variant="ghost" size="sm" onClick={() => navigate("/complaints")} className="flex items-center gap-1.5 text-amber-600 hover:text-amber-700 hover:bg-amber-50">
                                <ShieldAlert className="w-4 h-4" />
                                <span className="hidden md:inline">Khiếu nại</span>
                            </Button>
                            <div className="flex items-center gap-1 ml-1 pl-2 border-l border-gray-200">
                                <button
                                    type="button"
                                    onClick={() => navigate("/profile")}
                                    className="flex h-9 w-9 items-center justify-center overflow-hidden rounded-full p-0.5 text-gray-400 transition hover:bg-gray-100 hover:text-[#e60023] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#e60023]"
                                    aria-label="Mở hồ sơ cá nhân"
                                    title="Hồ sơ cá nhân"
                                >
                                    <UserCircle className="h-7 w-7" />
                                </button>
                                <Button
                                    variant="ghost"
                                    size="sm"
                                    onClick={() => {
                                        logout();
                                        navigate("/");
                                    }}
                                    className="text-red-600 hover:bg-red-50 hover:text-red-700"
                                    aria-label="Đăng xuất"
                                >
                                    <LogOut className="w-4 h-4" />
                                    <span className="hidden md:inline ml-1">Đăng xuất</span>
                                </Button>
                            </div>
                        </div>
                    ) : (
                        <Button
                            variant="brand"
                            onClick={() => navigate("/login")}
                            className="rounded-full px-5"
                        >
                            Đăng nhập
                        </Button>
                    )}
                </div>
            </div>
        </header>
    );
}
