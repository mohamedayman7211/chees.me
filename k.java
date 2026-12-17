const boardElement = document.getElementById("board");
const statusElement = document.getElementById("status");
const resetBtn = document.getElementById("resetBtn");
const gameModeSelect = document.getElementById("gameMode");
const moveHistoryElement = document.getElementById("moveHistory");
const promotionModal = document.getElementById("promotionModal");

const pieceSymbols = {
  w: { k: "♔", q: "♕", r: "♖", b: "♗", n: "♘", p: "♙" },
  b: { k: "♚", q: "♛", r: "♜", b: "♝", n: "♞", p: "♟" }
};

const pieceValues = { p: 10, n: 32, b: 33, r: 50, q: 90, k: 20000 };

class ChessEngine {
  constructor() {
    this.reset();
  }

  reset() {
    this.board = Array.from({ length: 8 }, () => Array(8).fill(null));
    const backRank = ["r", "n", "b", "q", "k", "b", "n", "r"];

    for (let c = 0; c < 8; c++) {
      this.board[0][c] = { color: "b", type: backRank[c] };
      this.board[1][c] = { color: "b", type: "p" };
      this.board[6][c] = { color: "w", type: "p" };
      this.board[7][c] = { color: "w", type: backRank[c] };
    }

    this.turn = "w";
    this.castling = {
      w: { kingSide: true, queenSide: true },
      b: { kingSide: true, queenSide: true }
    };
    this.enPassant = null;
    this.history = [];
    this.lastMove = null;
  }

  cloneState() {
    return {
      board: this.board.map(row => row.map(cell => (cell ? { ...cell } : null))),
      turn: this.turn,
      castling: {
        w: { ...this.castling.w },
        b: { ...this.castling.b }
      },
      enPassant: this.enPassant ? { ...this.enPassant } : null,
      history: [...this.history],
      lastMove: this.lastMove ? { ...this.lastMove } : null
    };
  }

  restoreState(state) {
    this.board = state.board;
    this.turn = state.turn;
    this.castling = state.castling;
    this.enPassant = state.enPassant;
    this.history = state.history;
    this.lastMove = state.lastMove;
  }

  inBounds(r, c) {
    return r >= 0 && r < 8 && c >= 0 && c < 8;
  }

  toAlgebraic(r, c) {
    return String.fromCharCode(97 + c) + (8 - r);
  }

  findKing(color, board = this.board) {
    for (let r = 0; r < 8; r++) {
      for (let c = 0; c < 8; c++) {
        const p = board[r][c];
        if (p && p.color === color && p.type === "k") {
          return { r, c };
        }
      }
    }
    return null;
  }

  isSquareAttacked(r, c, byColor, board = this.board) {
    // هجوم البيادق
    const pawnDir = byColor === "w" ? 1 : -1;
    for (const dc of [-1, 1]) {
      const pr = r + pawnDir;
      const pc = c + dc;
      if (this.inBounds(pr, pc)) {
        const p = board[pr][pc];
        if (p && p.color === byColor && p.type === "p") return true;
      }
    }

    // هجوم الحصان
    const knightJumps = [
      [-2, -1], [-2, 1], [-1, -2], [-1, 2],
      [1, -2], [1, 2], [2, -1], [2, 1]
    ];
    for (const [dr, dc] of knightJumps) {
      const nr = r + dr;
      const nc = c + dc;
      if (this.inBounds(nr, nc)) {
        const p = board[nr][nc];
        if (p && p.color === byColor && p.type === "n") return true;
      }
    }

    // هجوم الملك
    for (let dr = -1; dr <= 1; dr++) {
      for (let dc = -1; dc <= 1; dc++) {
        if (dr === 0 && dc === 0) continue;
        const kr = r + dr;
        const kc = c + dc;
        if (this.inBounds(kr, kc)) {
          const p = board[kr][kc];
          if (p && p.color === byColor && p.type === "k") return true;
        }
      }
    }

    // هجوم المستقيمات (القلعة والوزير)
    const straightDirs = [[-1, 0], [1, 0], [0, -1], [0, 1]];
    for (const [dr, dc] of straightDirs) {
      let nr = r + dr;
      let nc = c + dc;
      while (this.inBounds(nr, nc)) {
        const p = board[nr][nc];
        if (p) {
          if (p.color === byColor && (p.type === "r" || p.type === "q")) return true;
          break;
        }
        nr += dr;
        nc += dc;
      }
    }

    // هجوم الأقطار (الفيل والوزير)
    const diagDirs = [[-1, -1], [-1, 1], [1, -1], [1, 1]];
    for (const [dr, dc] of diagDirs) {
      let nr = r + dr;
      let nc = c + dc;
      while (this.inBounds(nr, nc)) {
        const p = board[nr][nc];
        if (p) {
          if (p.color === byColor && (p.type === "b" || p.type === "q")) return true;
          break;
        }
        nr += dr;
        nc += dc;
      }
    }

    return false;
  }

  inCheck(color = this.turn) {
    const kingPos = this.findKing(color);
    if (!kingPos) return false;
    const enemy = color === "w" ? "b" : "w";
    return this.isSquareAttacked(kingPos.r, kingPos.c, enemy);
  }

  generatePseudoMoves(color = this.turn) {
    const moves = [];
    const enemy = color === "w" ? "b" : "w";

    for (let r = 0; r < 8; r++) {
      for (let c = 0; c < 8; c++) {
        const piece = this.board[r][c];
        if (!piece || piece.color !== color) continue;

        if (piece.type === "p") {
          const dir = color === "w" ? -1 : 1;
          const startRow = color === "w" ? 6 : 1;
          const promoRow = color === "w" ? 0 : 7;

          // خطوة للأمام
          if (this.inBounds(r + dir, c) && !this.board[r + dir][c]) {
            if (r + dir === promoRow) {
              for (const promo of ["q", "r", "b", "n"]) {
                moves.push({ from: { r, c }, to: { r: r + dir, c }, promotion: promo });
              }
            } else {
              moves.push({ from: { r, c }, to: { r: r + dir, c } });
            }

            // خطوتان من الصف الابتدائي
            if (r === startRow && !this.board[r + dir * 2][c]) {
              moves.push({
                from: { r, c },
                to: { r: r + dir * 2, c },
                doublePawn: { r: r + dir, c }
              });
            }
          }

          // أكل قطري وأكل بالتجاوز
          for (const dc of [-1, 1]) {
            const nr = r + dir;
            const nc = c + dc;
            if (!this.inBounds(nr, nc)) continue;

            const target = this.board[nr][nc];
            if (target && target.color === enemy) {
              if (nr === promoRow) {
                for (const promo of ["q", "r", "b", "n"]) {
                  moves.push({ from: { r, c }, to: { r: nr, c: nc }, captured: target, promotion: promo });
                }
              } else {
                moves.push({ from: { r, c }, to: { r: nr, c: nc }, captured: target });
              }
            } else if (this.enPassant && this.enPassant.r === nr && this.enPassant.c === nc) {
              moves.push({
                from: { r, c },
                to: { r: nr, c: nc },
                enPassantCapture: { r, c: nc },
                captured: this.board[r][nc]
              });
            }
          }
        }

        if (piece.type === "n") {
          const jumps = [
            [-2, -1], [-2, 1], [-1, -2], [-1, 2],
            [1, -2], [1, 2], [2, -1], [2, 1]
          ];
          for (const [dr, dc] of jumps) {
            const nr = r + dr;
            const nc = c + dc;
            if (!this.inBounds(nr, nc)) continue;
            const target = this.board[nr][nc];
            if (!target || target.color === enemy) {
              moves.push({ from: { r, c }, to: { r: nr, c: nc }, captured: target || null });
            }
          }
        }

        if (piece.type === "b" || piece.type === "r" || piece.type === "q") {
          const dirs = [];
          if (piece.type === "b" || piece.type === "q") {
            dirs.push([-1, -1], [-1, 1], [1, -1], [1, 1]);
          }
          if (piece.type === "r" || piece.type === "q") {
            dirs.push([-1, 0], [1, 0], [0, -1], [0, 1]);
          }

          for (const [dr, dc] of dirs) {
            let nr = r + dr;
            let nc = c + dc;
            while (this.inBounds(nr, nc)) {
              const target = this.board[nr][nc];
              if (!target) {
                moves.push({ from: { r, c }, to: { r: nr, c: nc } });
              } else {
                if (target.color === enemy) {
                  moves.push({ from: { r, c }, to: { r: nr, c: nc }, captured: target });
                }
                break;
              }
              nr += dr;
              nc += dc;
            }
          }
        }

        if (piece.type === "k") {
          for (let dr = -1; dr <= 1; dr++) {
            for (let dc = -1; dc <= 1; dc++) {
              if (dr === 0 && dc === 0) continue;
              const nr = r + dr;
              const nc = c + dc;
              if (!this.inBounds(nr, nc)) continue;
              const target = this.board[nr][nc];
              if (!target || target.color === enemy) {
                moves.push({ from: { r, c }, to: { r: nr, c: nc }, captured: target || null });
              }
            }
          }

          // التبييت (Castling)
          const homeRow = color === "w" ? 7 : 0;
          if (r === homeRow && c === 4 && !this.isSquareAttacked(homeRow, 4, enemy)) {
            if (
              this.castling[color].kingSide &&
              !this.board[homeRow][5] &&
              !this.board[homeRow][6] &&
              !this.isSquareAttacked(homeRow, 5, enemy) &&
              !this.isSquareAttacked(homeRow, 6, enemy)
            ) {
              moves.push({
                from: { r: homeRow, c: 4 },
                to: { r: homeRow, c: 6 },
                castle: "kingSide"
              });
            }

            if (
              this.castling[color].queenSide &&
              !this.board[homeRow][3] &&
              !this.board[homeRow][2] &&
              !this.board[homeRow][1] &&
              !this.isSquareAttacked(homeRow, 3, enemy) &&
              !this.isSquareAttacked(homeRow, 2, enemy)
            ) {
              moves.push({
                from: { r: homeRow, c: 4 },
                to: { r: homeRow, c: 2 },
                castle: "queenSide"
              });
            }
          }
        }
      }
    }

    return moves;
  }

  getLegalMoves(color = this.turn) {
    const pseudo = this.generatePseudoMoves(color);
    const legal = [];
    const snapshot = this.cloneState();

    for (const move of pseudo) {
      this.applyMoveRaw(move);
      if (!this.inCheck(color)) {
        legal.push(move);
      }
      this.restoreState(snapshot);
    }

    return legal;
  }

  applyMoveRaw(move) {
    const piece = this.board[move.from.r][move.from.c];
    this.board[move.from.r][move.from.c] = null;
    this.board[move.to.r][move.to.c] = {
      color: piece.color,
      type: move.promotion || piece.type
    };

    if (move.enPassantCapture) {
      this.board[move.enPassantCapture.r][move.enPassantCapture.c] = null;
    }

    if (move.castle === "kingSide") {
      const r = move.from.r;
      this.board[r][5] = this.board[r][7];
      this.board[r][7] = null;
    } else if (move.castle === "queenSide") {
      const r = move.from.r;
      this.board[r][3] = this.board[r][0];
      this.board[r][0] = null;
    }

    // تحديث حقوق التبييت
    if (piece.type === "k") {
      this.castling[piece.color].kingSide = false;
      this.castling[piece.color].queenSide = false;
    }
    if (piece.type === "r") {
      if (move.from.r === 7 && move.from.c === 0) this.castling.w.queenSide = false;
      if (move.from.r === 7 && move.from.c === 7) this.castling.w.kingSide = false;
      if (move.from.r === 0 && move.from.c === 0) this.castling.b.queenSide = false;
      if (move.from.r === 0 && move.from.c === 7) this.castling.b.kingSide = false;
    }

    this.enPassant = move.doublePawn ? move.doublePawn : null;
    this.lastMove = { from: move.from, to: move.to };
    this.turn = this.turn === "w" ? "b" : "w";
  }

  makeMove(from, to, promotion = "q") {
    const legal = this.getLegalMoves(this.turn);
    const matched = legal.find(
      m =>
        m.from.r === from.r &&
        m.from.c === from.c &&
        m.to.r === to.r &&
        m.to.c === to.c &&
        (!m.promotion || m.promotion === promotion)
    );

    if (!matched) return null;

    const movingPiece = this.board[from.r][from.c];
    const notation = `${movingPiece.type.toUpperCase()}${this.toAlgebraic(from.r, from.c)}→${this.toAlgebraic(to.r, to.c)}${matched.promotion ? "=" + matched.promotion.toUpperCase() : ""}`;

    this.applyMoveRaw(matched);
    this.history.push(notation);
    return matched;
  }

  isCheckmate() {
    return this.inCheck(this.turn) && this.getLegalMoves(this.turn).length === 0;
  }

  isDraw() {
    return !this.inCheck(this.turn) && this.getLegalMoves(this.turn).length === 0;
  }

  isGameOver() {
    return this.isCheckmate() || this.isDraw();
  }
}

const engine = new ChessEngine();
let selectedSquare = null;
let pendingPromotion = null;

function playSound(type) {
  try {
    const AudioCtx = window.AudioContext || window.webkitAudioContext;
    if (!AudioCtx) return;
    const ctx = new AudioCtx();
    const osc = ctx.createOscillator();
    const gain = ctx.createGain();
    osc.connect(gain);
    gain.connect(ctx.destination);

    if (type === "capture") {
      osc.frequency.value = 180;
      osc.type = "triangle";
    } else if (type === "check") {
      osc.frequency.value = 520;
      osc.type = "sawtooth";
    } else {
      osc.frequency.value = 320;
      osc.type = "sine";
    }

    gain.gain.setValueAtTime(0.14, ctx.currentTime);
    gain.gain.exponentialRampToValueAtTime(0.001, ctx.currentTime + 0.14);
    osc.start();
    osc.stop(ctx.currentTime + 0.14);
  } catch (_) {}
}

function renderBoard() {
  boardElement.innerHTML = "";
  const validTargets = selectedSquare
    ? engine
        .getLegalMoves(engine.turn)
        .filter(m => m.from.r === selectedSquare.r && m.from.c === selectedSquare.c)
        .map(m => `${m.to.r},${m.to.c}`)
    : [];

  for (let r = 0; r < 8; r++) {
    for (let c = 0; c < 8; c++) {
      const squareDiv = document.createElement("div");
      const isLight = (r + c) % 2 === 0;
      squareDiv.classList.add("square", isLight ? "light" : "dark");

      if (selectedSquare && selectedSquare.r === r && selectedSquare.c === c) {
        squareDiv.classList.add("selected");
      }

      if (
        engine.lastMove &&
        ((engine.lastMove.from.r === r && engine.lastMove.from.c === c) ||
          (engine.lastMove.to.r === r && engine.lastMove.to.c === c))
      ) {
        squareDiv.classList.add("last-move");
      }

      if (validTargets.includes(`${r},${c}`)) {
        squareDiv.classList.add("valid-move");
      }

      const piece = engine.board[r][c];
      if (piece) {
        squareDiv.textContent = pieceSymbols[piece.color][piece.type];
      }

      squareDiv.addEventListener("click", () => handleSquareClick(r, c));
      boardElement.appendChild(squareDiv);
    }
  }

  updateStatus();
  updateHistory();
}

function handleSquareClick(r, c) {
  if (engine.isGameOver()) return;
  if (gameModeSelect.value === "ai" && engine.turn === "b") return;

  if (selectedSquare) {
    const piece = engine.board[selectedSquare.r][selectedSquare.c];
    const isPromoRank = piece && piece.type === "p" && (r === 0 || r === 7);
    const hasLegalMove = engine
      .getLegalMoves(engine.turn)
      .some(m => m.from.r === selectedSquare.r && m.from.c === selectedSquare.c && m.to.r === r && m.to.c === c);

    if (isPromoRank && hasLegalMove) {
      pendingPromotion = { from: selectedSquare, to: { r, c } };
      promotionModal.classList.remove("hidden");
      return;
    }

    if (executeMove(selectedSquare, { r, c }, "q")) return;
  }

  const clickedPiece = engine.board[r][c];
  if (clickedPiece && clickedPiece.color === engine.turn) {
    selectedSquare = { r, c };
  } else {
    selectedSquare = null;
  }
  renderBoard();
}

function executeMove(from, to, promotion = "q") {
  const result = engine.makeMove(from, to, promotion);
  if (!result) return null;

  selectedSquare = null;

  if (engine.inCheck(engine.turn)) playSound("check");
  else if (result.captured) playSound("capture");
  else playSound("move");

  renderBoard();

  if (gameModeSelect.value === "ai" && engine.turn === "b" && !engine.isGameOver()) {
    setTimeout(makeAIMove, 250);
  }
  return result;
}

function evaluateBoard() {
  let score = 0;
  for (let r = 0; r < 8; r++) {
    for (let c = 0; c < 8; c++) {
      const p = engine.board[r][c];
      if (p) {
        const val = pieceValues[p.type] || 0;
        score += p.color === "b" ? val : -val;
      }
    }
  }
  return score;
}

function minimax(depth, isMaximizing) {
  if (depth === 0 || engine.isGameOver()) {
    return evaluateBoard();
  }

  const moves = engine.getLegalMoves(engine.turn);
  const snapshot = engine.cloneState();

  if (isMaximizing) {
    let best = -Infinity;
    for (const m of moves) {
      engine.applyMoveRaw(m);
      best = Math.max(best, minimax(depth - 1, false));
      engine.restoreState(snapshot);
    }
    return best;
  } else {
    let best = Infinity;
    for (const m of moves) {
      engine.applyMoveRaw(m);
      best = Math.min(best, minimax(depth - 1, true));
      engine.restoreState(snapshot);
    }
    return best;
  }
}

function makeAIMove() {
  const moves = engine.getLegalMoves("b");
  if (moves.length === 0) return;

  let bestMove = moves[0];
  let bestScore = -Infinity;
  const snapshot = engine.cloneState();

  for (const m of moves) {
    engine.applyMoveRaw(m);
    const score = minimax(2, false);
    engine.restoreState(snapshot);
    if (score > bestScore) {
      bestScore = score;
      bestMove = m;
    }
  }

  executeMove(bestMove.from, bestMove.to, bestMove.promotion || "q");
}

document.querySelectorAll(".promo-choices button").forEach(btn => {
  btn.addEventListener("click", () => {
    if (!pendingPromotion) return;
    const piece = btn.getAttribute("data-piece");
    promotionModal.classList.add("hidden");
    executeMove(pendingPromotion.from, pendingPromotion.to, piece);
    pendingPromotion = null;
  });
});

function updateStatus() {
  const turnLabel = engine.turn === "w" ? "الأبيض" : "الأسود";
  if (engine.isCheckmate()) {
    const winner = engine.turn === "w" ? "الأسود" : "الأبيض";
    statusElement.textContent = `كش مات! الفائز هو: ${winner}`;
  } else if (engine.isDraw()) {
    statusElement.textContent = "انتهت اللعبة بالتعادل!";
  } else {
    statusElement.textContent = `دور اللاعب: ${turnLabel}` + (engine.inCheck(engine.turn) ? " — كش ملك!" : "");
  }
}

function updateHistory() {
  let html = "";
  for (let i = 0; i < engine.history.length; i += 2) {
    const moveNum = i / 2 + 1;
    const whiteMove = engine.history[i] || "";
    const blackMove = engine.history[i + 1] || "";
    html += `<div><strong>${moveNum}.</strong> ${whiteMove} &nbsp; ${blackMove}</div>`;
  }
  moveHistoryElement.innerHTML = html;
  moveHistoryElement.scrollTop = moveHistoryElement.scrollHeight;
}

function resetGame() {
  engine.reset();
  selectedSquare = null;
  pendingPromotion = null;
  promotionModal.classList.add("hidden");
  renderBoard();
}

resetBtn.addEventListener("click", resetGame);
gameModeSelect.addEventListener("change", resetGame);

renderBoard();